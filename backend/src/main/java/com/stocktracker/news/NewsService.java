package com.stocktracker.news;

import com.stocktracker.live.QuoteCache;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Quote;
import com.stocktracker.screener.ConstituentService;
import com.stocktracker.screener.ScreenerService;
import com.stocktracker.watchlist.WatchlistItem;
import com.stocktracker.watchlist.WatchlistRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every 15 minutes, checks recent news and sudden price moves for every stock on the
 * watchlist or a screener tab, and raises a green (good) or red (bad) flag with reasons.
 */
@Service
public class NewsService {

    private static final Logger log = LoggerFactory.getLogger(NewsService.class);
    /** Only news this recent counts as "sudden". */
    static final Duration RECENT = Duration.ofHours(72);
    /** A daily move this big (in %) is flagged on its own. */
    static final double BIG_MOVE_PCT = 3;
    private static final int MAX_HEADLINES = 4;

    /**
     * Headlines that say nothing about one company's prospects: market roundups that list many
     * stocks (so a move gets pinned on the wrong one), auto-generated daily price recaps (the
     * price move is checked separately), and routine schedule notices.
     */
    private static final java.util.regex.Pattern NOISE = java.util.regex.Pattern.compile(
            "(?i)stocks to watch|stocks in news|top gainers|top losers|gainers and losers|closing bell|opening bell"
                    + "|market highlights|market live|sensex today|nifty today|stock market today|market wrap"
                    + "|weekly recap|in 2026:|stocks in 2026|results date|earnings date|share price history"
                    + "|what to expect|q[1-4] preview|\\b(mon|tues|wednes|thurs|fri)day\\b.*\\b(under|out)performs\\b");

    public enum Level { GOOD, BAD, MIXED }

    /** Why a flag was raised: a headline, or the price move itself. */
    public record Reason(String type, String text, String source, String url, Instant publishedAt,
                         int sentiment, String term) {
    }

    public record Flag(String key, Level level, int score, String summary, List<Reason> reasons, Instant checkedAt) {
    }

    /** Common short names used in headlines, where the official name is rarely written out. */
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("LT", "L&T"), Map.entry("M&M", "Mahindra"), Map.entry("BAJAJ-AUTO", "Bajaj Auto"),
            Map.entry("HDFCBANK", "HDFC Bank"), Map.entry("ICICIBANK", "ICICI Bank"), Map.entry("SBIN", "SBI"),
            Map.entry("KOTAKBANK", "Kotak"), Map.entry("AXISBANK", "Axis Bank"), Map.entry("BHARTIARTL", "Airtel"),
            Map.entry("ETERNAL", "Zomato"), Map.entry("TMPV", "Tata Motors"), Map.entry("INFY", "Infosys"),
            Map.entry("HINDUNILVR", "HUL"), Map.entry("ULTRACEMCO", "UltraTech"), Map.entry("JIOFIN", "Jio Financial"),
            Map.entry("SBILIFE", "SBI Life"), Map.entry("HDFCLIFE", "HDFC Life"), Map.entry("POWERGRID", "Power Grid"),
            // Nifty Midcap Select
            Map.entry("PAYTM", "Paytm"), Map.entry("POLICYBZR", "Policybazaar"), Map.entry("LICI", "LIC"),
            Map.entry("INDHOTEL", "IHCL"), Map.entry("GVT&D", "GE Vernova T&D"), Map.entry("NAUKRI", "Naukri"),
            Map.entry("INDUSINDBK", "IndusInd"), Map.entry("FEDERALBNK", "Federal Bank"), Map.entry("AUBANK", "AU Bank"),
            Map.entry("INDIANB", "Indian Bank"), Map.entry("INDUSTOWER", "Indus Towers"), Map.entry("YESBANK", "Yes Bank"),
            Map.entry("HEROMOTOCO", "Hero MotoCorp"), Map.entry("BHARATFORG", "Bharat Forge"), Map.entry("MCX", "MCX"));

    private final GoogleNewsClient news;
    private final ConstituentService constituents;
    private final MarketDataProvider provider;
    private final ScreenerService screener;
    private final WatchlistRepository watchlist;
    private final QuoteCache quotes;
    private final Map<String, Flag> flags = new ConcurrentHashMap<>();
    /** Back-off after Google says "too many requests": no checks until then; doubles each time. */
    private volatile Instant pausedUntil = Instant.EPOCH;
    private volatile Duration backoff = MIN_BACKOFF;
    static final Duration MIN_BACKOFF = Duration.ofMinutes(15);
    static final Duration MAX_BACKOFF = Duration.ofHours(2);

    public NewsService(GoogleNewsClient news, ConstituentService constituents, MarketDataProvider provider,
                       ScreenerService screener, WatchlistRepository watchlist, QuoteCache quotes) {
        this.news = news;
        this.constituents = constituents;
        this.provider = provider;
        this.screener = screener;
        this.watchlist = watchlist;
        this.quotes = quotes;
    }

    /** Current flags by stock key; stocks with nothing notable are left out. */
    public Map<String, Flag> flags() {
        return Map.copyOf(flags);
    }

    /** First run after the screener has had time to finish its first scan. */
    @Scheduled(fixedDelayString = "${news.refresh-interval:900000}", initialDelayString = "${news.initial-delay:45000}")
    public void refresh() {
        if (Instant.now().isBefore(pausedUntil)) return;
        Set<String> keys = new LinkedHashSet<>();
        watchlist.findAll().stream().map(WatchlistItem::toInstrument).map(Instrument::key).forEach(keys::add);
        keys.addAll(screener.pickedKeys());
        Instant now = Instant.now();
        int checked = 0;
        for (String key : keys) {
            try {
                Flag flag = check(key, now);
                if (flag == null) flags.remove(key);
                else flags.put(key, flag);
                checked++;
            } catch (org.springframework.web.client.HttpClientErrorException.TooManyRequests e) {
                // Keep the flags we have, stop this round, and come back later.
                pausedUntil = Instant.now().plus(backoff);
                log.warn("Google News is rate-limiting; pausing news checks for {} min", backoff.toMinutes());
                backoff = backoff.multipliedBy(2).compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : backoff.multipliedBy(2);
                break;
            } catch (RuntimeException e) {
                log.warn("News check failed for {}: {}", key, e.getClass().getSimpleName());
            }
            pause();
        }
        if (checked == keys.size()) backoff = MIN_BACKOFF;
        flags.keySet().retainAll(keys);
        log.info("News: checked {} of {} stocks, {} flagged", checked, keys.size(), flags.size());
    }

    private Flag check(String key, Instant now) {
        Instrument instrument = parse(key);
        // Official index name first (no extra request); the data source's name otherwise.
        String name = cleanName(constituents.find(instrument.symbol()).map(ConstituentService.Constituent::name)
                .orElseGet(() -> provider.companyName(instrument)));
        String alias = ALIASES.get(instrument.symbol());
        List<String> names = new ArrayList<>();
        if (name != null) names.add(name);
        if (alias != null) names.add(alias);
        if (names.isEmpty()) names.add(instrument.symbol());

        String who = names.stream().map(n -> "\"" + n + "\"").collect(java.util.stream.Collectors.joining(" OR "));
        String query = "(" + who + ") (shares OR stock OR NSE OR BSE) when:3d";
        List<GoogleNewsClient.Article> articles = news.search(query);
        Double move = quotes.get(key).map(Quote::changePercent).map(d -> d.doubleValue())
                .orElseGet(() -> screener.change1d(key).orElse(null));
        return evaluate(key, names, articles, move, now);
    }

    /** Combines headlines and the day's move into a flag, or null if nothing stands out. Package-private for tests. */
    static Flag evaluate(String key, List<String> names, List<GoogleNewsClient.Article> articles, Double movePct,
                         Instant now) {
        List<Reason> reasons = new ArrayList<>();
        int score = 0;

        if (movePct != null && Math.abs(movePct) >= BIG_MOVE_PCT) {
            int s = movePct > 0 ? 2 : -2;
            score += s;
            reasons.add(new Reason("price", String.format("Sudden move: %s%.1f%% today", movePct > 0 ? "+" : "", movePct),
                    null, null, now, s, null));
        }

        Set<String> seen = new HashSet<>();
        int headlines = 0;
        for (GoogleNewsClient.Article a : articles) {
            if (headlines >= MAX_HEADLINES) break;
            if (Duration.between(a.publishedAt(), now).compareTo(RECENT) > 0) continue;
            if (!mentions(a.title(), names) || NOISE.matcher(a.title()).find()) continue;
            NewsSentiment.Score s = NewsSentiment.score(a.title());
            if (s.value() == 0) continue;
            // Many outlets run the same story; count it once.
            if (!seen.add(storyKey(a.title()))) continue;
            score += s.value();
            headlines++;
            reasons.add(new Reason("news", a.title(), a.source(), a.url(), a.publishedAt(), s.value(), s.term()));
        }
        // Flag only strong signals: a net score of 2+ either way (two good headlines, one strongly
        // good one, a big move...), or strong news pulling both ways.
        boolean strongGood = reasons.stream().anyMatch(r -> r.sentiment() >= 2);
        boolean strongBad = reasons.stream().anyMatch(r -> r.sentiment() <= -2);
        Level level;
        if (score >= 2) level = Level.GOOD;
        else if (score <= -2) level = Level.BAD;
        else if (strongGood && strongBad) level = Level.MIXED;
        else return null;
        String summary = switch (level) {
            case GOOD -> "Good news";
            case BAD -> "Bad news";
            case MIXED -> "Mixed news";
        } + ": " + reasons.get(reasons.size() > 1 && reasons.get(0).type().equals("price") ? 1 : 0).text();
        return new Flag(key, level, score, summary, reasons, now);
    }

    /**
     * True if the headline names the company: its full name, its first two words for longer
     * names ("Kotak Mahindra" for "Kotak Mahindra Bank"), or a known short name. Whole words only,
     * so "SBI" doesn't match inside other words.
     */
    static boolean mentions(String title, List<String> names) {
        String t = " " + title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9&]+", " ") + " ";
        for (String n : names) {
            String full = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9&]+", " ").trim();
            if (t.contains(" " + full + " ")) return true;
            String[] words = full.split(" ");
            if (words.length >= 3 && t.contains(" " + words[0] + " " + words[1] + " ")) return true;
        }
        return false;
    }

    /** Rough identity of a story: its first four significant words. */
    static String storyKey(String title) {
        String[] words = title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String w : words) {
            if (w.length() < 3) continue;
            sb.append(w).append(' ');
            if (++n == 4) break;
        }
        return sb.toString();
    }

    static String cleanName(String name) {
        if (name == null || name.isBlank()) return null;
        return name.replaceAll("(?i)\\s*(limited|ltd\\.?)\\s*$", "").replaceAll("(?i)\\s*\\(india\\)", "")
                .replaceAll("(?i)^the\\s+", "").trim();
    }

    private static Instrument parse(String key) {
        int colon = key.indexOf(':');
        return new Instrument(Exchange.valueOf(key.substring(0, colon)), key.substring(colon + 1));
    }

    private static void pause() {
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
