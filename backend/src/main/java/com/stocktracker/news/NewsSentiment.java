package com.stocktracker.news;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scores a news headline as good (+) or bad (-) for the stock, from a list of finance terms.
 * Transparent and predictable rather than clever: the matched term is shown as the reason,
 * so you can judge it yourself. It reads headlines only, not full articles.
 */
public final class NewsSentiment {

    /** Result: score from -2 (strongly bad) to +2 (strongly good), and the term that decided it. */
    public record Score(int value, String term) {
        public static final Score NEUTRAL = new Score(0, null);
    }

    // Order matters: longer phrases are listed before the words inside them.
    private static final Map<String, Integer> TERMS = new LinkedHashMap<>();

    static {
        // Strongly bad
        for (String t : new String[]{"fraud", "raid", "raids", "scam", "default", "defaults", "insolvency",
                "bankruptcy", "plunge", "plunges", "plummets", "crash", "crashes", "tanks", "slumps", "sebi ban",
                "arrested", "forensic audit", "money laundering", "downgraded to sell", "lower circuit"}) {
            TERMS.put(t, -2);
        }
        // Strongly good
        for (String t : new String[]{"record profit", "profit doubles", "upper circuit", "soars", "skyrockets",
                "bags mega order", "wins mega order", "buyback", "bonus issue", "upgraded to buy"}) {
            TERMS.put(t, 2);
        }
        // Bad
        for (String t : new String[]{"profit falls", "profit drops", "profit declines", "net loss", "loss widens",
                "misses estimates", "misses", "downgrade", "downgrades", "cuts target", "target cut", "sell rating",
                "probe", "investigation", "penalty", "fined", "fine of", "show cause notice", "lawsuit",
                "tax demand", "resigns", "resignation", "steps down", "strike", "recall", "pledge", "block deal",
                "stake sale", "offloads", "fall", "falls", "falling", "drops", "declines", "slides", "slips", "sinks",
                "tumbles", "weak", "lower", "loses", "losses", "underperforms", "sell-off", "selloff", "outflow",
                "concerns", "warning", "warns", "headwinds", "margin pressure", "shutdown", "halts", "rejects"}) {
            TERMS.putIfAbsent(t, -1);
        }
        // Good
        for (String t : new String[]{"profit rises", "profit jumps", "profit surges", "profit grows", "beats estimates",
                "beats", "upgrade", "upgrades", "raises target", "target raised", "buy rating", "outperform",
                "order win", "wins order", "bags order", "bags", "secures", "contract", "approval", "approves",
                "nod", "dividend", "acquires", "acquisition", "expansion", "expands", "launches", "partnership",
                "record high", "all-time high", "52-week high", "rallies", "rally", "surges", "jumps", "gains",
                "rises", "climbs", "higher", "strong", "robust", "growth", "inflow", "stake buy", "outperforms"}) {
            TERMS.putIfAbsent(t, 1);
        }
    }

    private static final Pattern NEGATION = Pattern.compile("\\b(no|not|denies|despite|without)\\b");

    private NewsSentiment() {
    }

    /** Terms longest first, so "profit falls" is matched before "falls". */
    private static final java.util.List<Map.Entry<Pattern, Integer>> PATTERNS = TERMS.entrySet().stream()
            .sorted((x, y) -> y.getKey().length() - x.getKey().length())
            .map(e -> Map.entry(Pattern.compile("\\b" + Pattern.quote(e.getKey()) + "\\b"), e.getValue()))
            .toList();

    /**
     * Adds up every term found (each phrase once, longest first), clamped to -2..+2.
     * The reported term is the strongest one that agrees with the overall direction.
     */
    public static Score score(String headline) {
        if (headline == null || headline.isBlank()) return Score.NEUTRAL;
        StringBuilder h = new StringBuilder(" " + headline.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9%&\\- ]", " ") + " ");
        int total = 0;
        String best = null;
        int bestAbs = 0;
        java.util.List<Map.Entry<String, Integer>> found = new java.util.ArrayList<>();
        for (Map.Entry<Pattern, Integer> e : PATTERNS) {
            Matcher m = e.getKey().matcher(h);
            if (!m.find()) continue;
            // "no fraud found", "denies probe": a negated term doesn't count.
            String before = h.substring(Math.max(0, m.start() - 20), m.start());
            boolean negated = NEGATION.matcher(before).find();
            String term = h.substring(m.start(), m.end());
            // Blank the phrase out so the words inside it aren't counted again.
            for (int i = m.start(); i < m.end(); i++) h.setCharAt(i, ' ');
            if (negated) continue;
            total += e.getValue();
            found.add(Map.entry(term, e.getValue()));
        }
        if (total == 0) return Score.NEUTRAL;
        for (Map.Entry<String, Integer> f : found) {
            if (Integer.signum(f.getValue()) == Integer.signum(total) && Math.abs(f.getValue()) > bestAbs) {
                best = f.getKey();
                bestAbs = Math.abs(f.getValue());
            }
        }
        return new Score(Math.max(-2, Math.min(2, total)), best);
    }
}
