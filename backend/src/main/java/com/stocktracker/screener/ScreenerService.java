package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Timeframe;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToDoubleFunction;

/**
 * Scans each {@link IndexUniverse} and ranks low-risk, steady uptrends for each {@link Horizon}.
 * One download of 2-year daily history per stock feeds both horizons. Downloads run a few at
 * a time to stay well inside the data source's rate limits.
 *
 * <p>This ranks past behaviour. It does not predict or guarantee future returns.
 */
@Service
public class ScreenerService {

    private static final Logger log = LoggerFactory.getLogger(ScreenerService.class);

    public record Pick(
            int rank, String key, String symbol, String name, String industry, double price, double change1d,
            double target, double stopLoss, double rewardToRisk, double return1m, double return6m,
            double volatility, double maxDrawdown, double rsi14, double hitRate, String risk, List<String> reasons,
            SwingSetup.Setup setup, double buyLow, double buyHigh, boolean stopCapped) {
    }

    public record Result(
            IndexUniverse universe, String universeLabel, Horizon horizon, String status, Instant computedAt,
            int scanned, int passed, List<Pick> picks, List<String> criteria, double breadth, boolean marketUp) {
    }

    /** Everything the page needs in one response: every index, every horizon. */
    public record Overview(boolean scanning, Map<IndexUniverse, Map<Horizon, Result>> results) {
    }

    private final MarketDataProvider provider;
    private final ConstituentService constituents;
    private final ScreenerProperties props;
    private final PaperTradeService paperTrades;
    private final ExecutorService pool;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Map<IndexUniverse, Map<Horizon, Result>> latest = new EnumMap<>(IndexUniverse.class);

    public ScreenerService(MarketDataProvider provider, ConstituentService constituents, ScreenerProperties props,
                           PaperTradeService paperTrades) {
        this.paperTrades = paperTrades;
        this.provider = provider;
        this.constituents = constituents;
        this.props = props;
        this.pool = Executors.newFixedThreadPool(props.parallelism(), r -> {
            Thread t = new Thread(r, "screener");
            t.setDaemon(true);
            return t;
        });
        for (IndexUniverse u : IndexUniverse.values()) {
            Map<Horizon, Result> byHorizon = new EnumMap<>(Horizon.class);
            for (Horizon h : Horizon.values()) {
                byHorizon.put(h, new Result(u, u.label(), h, "running", null, 0, 0, List.of(), criteria(u, h), 0, false));
            }
            latest.put(u, byHorizon);
        }
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }

    public synchronized Overview overview() {
        Map<IndexUniverse, Map<Horizon, Result>> copy = new LinkedHashMap<>();
        latest.forEach((u, m) -> copy.put(u, Map.copyOf(m)));
        return new Overview(running.get(), copy);
    }

    public synchronized Result latest(IndexUniverse universe, Horizon horizon) {
        return latest.get(universe).get(horizon);
    }

    /** Keys of every stock currently picked on any tab. */
    public synchronized Set<String> pickedKeys() {
        Set<String> keys = new LinkedHashSet<>();
        latest.values().forEach(m -> m.values().forEach(r -> r.picks().forEach(p -> keys.add(p.key()))));
        return keys;
    }

    /** Today's % move for a picked stock, from the last scan. */
    public synchronized Optional<Double> change1d(String key) {
        return latest.values().stream().flatMap(m -> m.values().stream()).flatMap(r -> r.picks().stream())
                .filter(p -> p.key().equals(key)).map(Pick::change1d).findFirst();
    }

    /** Re-scan on a timer (first run shortly after start-up). */
    @Scheduled(fixedDelayString = "${screener.refresh-interval:1800000}", initialDelay = 3000)
    public void refresh() {
        if (!running.compareAndSet(false, true)) return;
        long started = System.currentTimeMillis();
        try {
            Map<IndexUniverse, Map<Horizon, Result>> next = new EnumMap<>(IndexUniverse.class);
            for (IndexUniverse u : IndexUniverse.values()) next.put(u, scan(u));
            synchronized (this) {
                latest.putAll(next);
            }
            log.info("Screener finished in {} s", (System.currentTimeMillis() - started) / 1000);
        } finally {
            running.set(false);
        }
    }

    private Map<Horizon, Result> scan(IndexUniverse u) {
        List<ConstituentService.Constituent> stocks = constituents.constituents(u);
        Map<String, StockAnalysis> analysed = new ConcurrentHashMap<>();
        Map<String, Long> lastBar = new ConcurrentHashMap<>();
        List<CompletableFuture<Void>> jobs = new ArrayList<>();
        for (ConstituentService.Constituent c : stocks) {
            jobs.add(CompletableFuture.runAsync(() -> {
                Instrument instrument = new Instrument(Exchange.NSE, c.symbol());
                try {
                    List<Candle> candles = provider.history(instrument, Timeframe.Y2);
                    StockAnalysis a = StockAnalysis.of(candles);
                    if (a != null) {
                        analysed.put(instrument.key(), a);
                        lastBar.put(instrument.key(), candles.get(candles.size() - 1).time());
                    }
                } catch (RuntimeException e) {
                    log.warn("Screener skipped {}: {}", instrument.key(), e.getMessage());
                }
                pause();
            }, pool));
        }
        CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).join();

        Map<String, ConstituentService.Constituent> info = new HashMap<>();
        stocks.forEach(c -> info.put("NSE:" + c.symbol(), c));
        Instant now = Instant.now();
        double breadth = SetupBacktest.breadth(analysed.values());
        boolean marketUp = breadth >= SetupBacktest.MARKET_BREADTH;
        Map<Horizon, Result> out = new EnumMap<>(Horizon.class);
        for (Horizon h : Horizon.values()) {
            List<Pick> picks = rank(u, h, analysed, info, props.picks());
            int passed = (int) analysed.values().stream().filter(a -> h.passes(a, u.maxVolatility())).count();
            out.put(h, new Result(u, u.label(), h, analysed.isEmpty() ? "unavailable" : "ready", now,
                    analysed.size(), passed, picks, criteria(u, h), Math.round(breadth * 10) / 10.0, marketUp));
            if (!analysed.isEmpty()) paperTrades.onScan(u, h, picks, marketUp, lastBar);
            log.info("Screener {} {}: scanned {}, {} passed, top {}", u, h, analysed.size(), passed,
                    picks.stream().map(Pick::symbol).toList());
        }
        return out;
    }

    static List<String> criteria(IndexUniverse u, Horizon h) {
        List<String> c = new ArrayList<>();
        c.add(u.label() + " stocks, list from niftyindices.com");
        c.add(String.format("Moderate swings: volatility under %.0f%% a year", u.maxVolatility()));
        c.addAll(h.criteria);
        return c;
    }

    /** Filter, then order by the average of the horizon's ranks. Package-private for tests. */
    static List<Pick> rank(IndexUniverse u, Horizon h, Map<String, StockAnalysis> analysed,
                           Map<String, ConstituentService.Constituent> info, int limit) {
        List<Map.Entry<String, StockAnalysis>> ok = analysed.entrySet().stream()
                .filter(e -> h.passes(e.getValue(), u.maxVolatility())).toList();
        Map<String, Double> score = new HashMap<>();
        for (ToDoubleFunction<StockAnalysis> measure : h.rankBy()) addRanks(ok, score, measure);

        List<Map.Entry<String, StockAnalysis>> ordered = new ArrayList<>(ok);
        ordered.sort(Comparator.comparingDouble((Map.Entry<String, StockAnalysis> e) -> score.get(e.getKey()))
                .thenComparing(Map.Entry::getKey));
        List<Pick> picks = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, ordered.size()); i++) {
            String key = ordered.get(i).getKey();
            picks.add(toPick(h, i + 1, key, info.get(key), ordered.get(i).getValue()));
        }
        return picks;
    }

    /** Lower value = better; adds each stock's position (0 = best) to its score. */
    private static void addRanks(List<Map.Entry<String, StockAnalysis>> list, Map<String, Double> score,
                                 ToDoubleFunction<StockAnalysis> key) {
        List<Map.Entry<String, StockAnalysis>> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparingDouble(e -> key.applyAsDouble(e.getValue())));
        for (int i = 0; i < sorted.size(); i++) score.merge(sorted.get(i).getKey(), (double) i, Double::sum);
    }

    static Pick toPick(Horizon h, int rank, String key, ConstituentService.Constituent info, StockAnalysis a) {
        double price = a.price();
        SwingSetup plan = SwingSetup.plan(h, a);
        double target = plan.target();
        double stop = plan.stopLoss();
        double rewardToRisk = plan.rewardToRisk(price);
        double hitRate = h.hitRate(a);
        double drawdown = h.drawdown(a);
        String risk = a.volatility() < h.lowRiskVolatility && drawdown < h.lowRiskDrawdown ? "Low" : "Moderate";

        List<String> reasons = new ArrayList<>();
        reasons.add(plan.reason());
        if (h == Horizon.WEEKLY) {
            reasons.add("Short-term uptrend above 20 & 50-day averages");
            reasons.add(String.format("Gained 3%%+ within a week in %.0f%% of past weeks", hitRate));
            reasons.add(String.format("Worst fall in the last month: %.1f%%", drawdown));
        } else {
            reasons.add("Uptrend above 50 & 200-day averages");
            reasons.add(String.format("Gained 5%%+ within a month in %.0f%% of past months", hitRate));
            reasons.add(String.format("Worst fall in 6 months: %.1f%%", drawdown));
        }
        if (a.rsi14() < 55) reasons.add("RSI " + Math.round(a.rsi14()) + ": room to rise, not overbought");

        String symbol = key.substring(key.indexOf(':') + 1);
        return new Pick(rank, key, symbol, info == null ? symbol : info.name(), info == null ? null : info.industry(),
                r2(price), r2(a.change1d()), r2(target), r2(stop), r2(rewardToRisk), r2(a.return1m()),
                r2(a.return6m()), r2(a.volatility()), r2(drawdown), r2(a.rsi14()), r2(hitRate), risk, reasons,
                plan.setup(), r2(plan.buyLow()), r2(plan.buyHigh()), plan.stopCapped());
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static void pause() {
        try {
            Thread.sleep(150);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
