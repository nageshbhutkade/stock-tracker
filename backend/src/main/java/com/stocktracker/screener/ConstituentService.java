package com.stocktracker.screener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Index constituents (symbol, company name, sector). Downloads the official lists from
 * niftyindices.com at most once a day, and falls back to the copy bundled with the app.
 */
@Service
public class ConstituentService {

    /** One stock in an index. */
    public record Constituent(String symbol, String name, String industry) {
    }

    private static final Logger log = LoggerFactory.getLogger(ConstituentService.class);
    private static final Duration MAX_AGE = Duration.ofHours(24);

    private record Cached(List<Constituent> list, Instant fetchedAt) {
    }

    private final RestClient http;
    private final boolean download;
    private final Map<IndexUniverse, Cached> cache = new EnumMap<>(IndexUniverse.class);
    private final Map<String, Constituent> bySymbol = new ConcurrentHashMap<>();

    public ConstituentService(RestClient.Builder builder,
                              @org.springframework.beans.factory.annotation.Value("${screener.download-constituents:true}")
                              boolean download) {
        this.download = download;
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(10));
        this.http = builder.baseUrl("https://niftyindices.com/IndexConstituent")
                .requestFactory(timeouts)
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; stock-tracker)")
                .build();
    }

    public synchronized List<Constituent> constituents(IndexUniverse universe) {
        Cached c = cache.get(universe);
        if (c != null && Duration.between(c.fetchedAt(), Instant.now()).compareTo(MAX_AGE) < 0) return c.list();
        List<Constituent> list = download(universe);
        if (list.isEmpty()) list = c != null ? c.list() : bundled(universe);
        cache.put(universe, new Cached(list, Instant.now()));
        list.forEach(k -> bySymbol.put(k.symbol(), k));
        return list;
    }

    /** Name and sector for a symbol from any index seen so far. */
    public Optional<Constituent> find(String symbol) {
        return Optional.ofNullable(bySymbol.get(symbol));
    }

    private List<Constituent> download(IndexUniverse universe) {
        if (!download) return List.of();
        try {
            String csv = http.get().uri("/" + universe.remoteFile()).retrieve().body(String.class);
            List<Constituent> list = parse(csv);
            // A short list means we got an error page, not the index.
            if (list.size() >= 20) return list;
            log.warn("Constituents for {} looked wrong ({} rows); using fallback", universe, list.size());
        } catch (RestClientException e) {
            log.warn("Constituents download failed for {}: {}; using fallback", universe, e.getMessage());
        }
        return List.of();
    }

    private static List<Constituent> bundled(IndexUniverse universe) {
        try {
            return parse(new ClassPathResource(universe.bundledFile()).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Missing bundled list " + universe.bundledFile(), e);
        }
    }

    /** Parses niftyindices' CSV: Company Name, Industry, Symbol, Series, ISIN Code. Package-private for tests. */
    static List<Constituent> parse(String csv) {
        List<Constituent> out = new ArrayList<>();
        if (csv == null) return out;
        String[] lines = csv.replace("\uFEFF", "").split("\\r?\\n");
        for (int i = 1; i < lines.length; i++) {
            List<String> f = fields(lines[i]);
            if (f.size() < 3 || f.get(2).isBlank()) continue;
            out.add(new Constituent(f.get(2).trim(), f.get(0).trim(), f.get(1).trim()));
        }
        return out;
    }

    /** Splits one CSV line, honouring double-quoted fields. */
    private static List<String> fields(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (ch == ',' && !quoted) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
