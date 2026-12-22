package com.stocktracker.news;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NewsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final List<String> LT = List.of("Larsen & Toubro", "L&T");

    private static GoogleNewsClient.Article article(String title, Duration ago) {
        return new GoogleNewsClient.Article(title, "Moneycontrol", "https://example.com/a", NOW.minus(ago));
    }

    @Test
    void scoresFinanceHeadlines() {
        assertThat(NewsSentiment.score("L&T bags mega order worth Rs 10,000 crore").value()).isEqualTo(2);
        assertThat(NewsSentiment.score("SEBI probe into Adani group firms").value()).isEqualTo(-1);
        assertThat(NewsSentiment.score("Income tax raid at company offices").value()).isEqualTo(-2);
        assertThat(NewsSentiment.score("Q3 profit falls 12% on weak demand").value()).isEqualTo(-2);
        assertThat(NewsSentiment.score("Company denies fraud allegations").value()).isZero();
        // Bad and good terms cancel out: "fall" vs "growth".
        assertThat(NewsSentiment.score("Net profit likely to see double-digit fall on subdued growth").value()).isZero();
        assertThat(NewsSentiment.score("Board meeting scheduled for Friday").value()).isZero();
        assertThat(NewsSentiment.score("Q3 profit falls 12% on weak demand").term()).isIn("profit falls", "weak");
    }

    @Test
    void goodHeadlinesRaiseGreenFlag() {
        NewsService.Flag flag = NewsService.evaluate("NSE:LT", LT, List.of(
                article("L&T wins order for metro project", Duration.ofHours(5)),
                article("Larsen & Toubro Q3 profit rises 15%", Duration.ofHours(9))), 0.4, NOW);

        assertThat(flag.level()).isEqualTo(NewsService.Level.GOOD);
        assertThat(flag.reasons()).hasSize(2);
        assertThat(flag.summary()).contains("wins order");
    }

    @Test
    void oneMildHeadlineIsNotEnough() {
        assertThat(NewsService.evaluate("NSE:LT", LT,
                List.of(article("L&T wins order for metro project", Duration.ofHours(5))), 0.4, NOW)).isNull();
    }

    @Test
    void skipsRoundupsAndDailyRecaps() {
        assertThat(NewsService.evaluate("NSE:LT", LT, List.of(
                article("Top gainers and losers: L&T rises 2%, Cipla falls", Duration.ofHours(1)),
                article("Larsen & Toubro slides Monday, underperforms market", Duration.ofHours(1)),
                article("Stocks to watch: L&T bags mega order", Duration.ofHours(1))), null, NOW)).isNull();
    }

    @Test
    void suddenDropRaisesRedFlagEvenWithoutNews() {
        NewsService.Flag flag = NewsService.evaluate("NSE:LT", LT, List.of(), -4.2, NOW);

        assertThat(flag.level()).isEqualTo(NewsService.Level.BAD);
        assertThat(flag.reasons().get(0).text()).isEqualTo("Sudden move: -4.2% today");
    }

    @Test
    void ignoresOldUnrelatedDuplicateAndNeutralHeadlines() {
        NewsService.Flag flag = NewsService.evaluate("NSE:LT", LT, List.of(
                article("L&T shares slump after weak quarter", Duration.ofDays(10)),      // too old
                article("Sensex falls 500 points on IT selling", Duration.ofHours(2)),    // doesn't name L&T
                article("Larsen & Toubro to hold AGM next week", Duration.ofHours(3)),    // neutral
                article("L&T secures contract from NHAI", Duration.ofHours(4)),
                article("L&T secures contract from NHAI worth crores", Duration.ofHours(6)), // same story
                article("L&T bags mega order in Middle East", Duration.ofHours(8))
        ), null, NOW);

        assertThat(flag.reasons()).extracting(NewsService.Reason::text)
                .containsExactly("L&T secures contract from NHAI", "L&T bags mega order in Middle East");
        assertThat(flag.level()).isEqualTo(NewsService.Level.GOOD);
    }

    @Test
    void nothingNotableGivesNoFlag() {
        assertThat(NewsService.evaluate("NSE:LT", LT, List.of(), 1.2, NOW)).isNull();
    }

    @Test
    void matchesWholeNamesOnly() {
        assertThat(NewsService.mentions("Kotak Mahindra gets RBI nod", List.of("Kotak Mahindra Bank"))).isTrue();
        assertThat(NewsService.mentions("State of the market today", List.of("State Bank of India"))).isFalse();
        assertThat(NewsService.mentions("SBI Life premiums rise", List.of("SBI"))).isTrue();
        assertThat(NewsService.cleanName("Larsen & Toubro Limited")).isEqualTo("Larsen & Toubro");
        assertThat(NewsService.cleanName("Info Edge (India) Ltd.")).isEqualTo("Info Edge");
    }

    @Test
    void parsesGoogleNewsRss() {
        String rss = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"><channel>
                  <item>
                    <title>Larsen &amp; Toubro slides Monday - MarketWatch</title>
                    <link>https://news.google.com/rss/articles/abc</link>
                    <pubDate>Mon, 21 Dec 2026 10:15:00 GMT</pubDate>
                    <source url="https://www.marketwatch.com">MarketWatch</source>
                  </item>
                </channel></rss>
                """;
        List<GoogleNewsClient.Article> items = GoogleNewsClient.parse(rss.getBytes(StandardCharsets.UTF_8));

        assertThat(items).hasSize(1);
        assertThat(items.get(0).title()).isEqualTo("Larsen & Toubro slides Monday");
        assertThat(items.get(0).source()).isEqualTo("MarketWatch");
        assertThat(items.get(0).publishedAt()).isEqualTo(Instant.parse("2026-12-21T10:15:00Z"));
    }
}
