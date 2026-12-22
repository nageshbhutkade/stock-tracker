package com.stocktracker.news;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Reads Google News search results (free RSS feed, Indian edition) for a query. */
@Component
public class GoogleNewsClient {

    /** One headline from the feed. */
    public record Article(String title, String source, String url, Instant publishedAt) {
    }

    private final RestClient http;

    public GoogleNewsClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(10));
        this.http = builder.baseUrl("https://news.google.com")
                .requestFactory(timeouts)
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; stock-tracker)")
                .build();
    }

    /** Headlines matching {@code query}, newest first. */
    public List<Article> search(String query) {
        byte[] xml = http.get()
                .uri(b -> b.path("/rss/search")
                        .queryParam("q", "{q}")
                        .queryParam("hl", "en-IN").queryParam("gl", "IN").queryParam("ceid", "IN:en")
                        .build(query))
                .retrieve()
                .body(byte[].class);
        List<Article> out = xml == null ? List.of() : parse(xml);
        return out.stream().sorted((a, b) -> b.publishedAt().compareTo(a.publishedAt())).toList();
    }

    /** Parses RSS items. Package-private for tests. */
    static List<Article> parse(byte[] xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            // The feed is untrusted input: no DTDs or external entities.
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setExpandEntityReferences(false);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            NodeList items = doc.getElementsByTagName("item");
            List<Article> out = new ArrayList<>(items.getLength());
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                String title = text(item, "title");
                String source = text(item, "source");
                Instant published = parseDate(text(item, "pubDate"));
                if (title == null || published == null) continue;
                // Google appends " - Publisher" to titles; the publisher is in <source> already.
                if (source != null && title.endsWith(" - " + source)) {
                    title = title.substring(0, title.length() - source.length() - 3);
                }
                out.add(new Article(title.trim(), source, text(item, "link"), published));
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String text(Element parent, String tag) {
        NodeList n = parent.getElementsByTagName(tag);
        return n.getLength() == 0 ? null : n.item(0).getTextContent();
    }

    private static Instant parseDate(String s) {
        try {
            return s == null ? null : ZonedDateTime.parse(s.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
