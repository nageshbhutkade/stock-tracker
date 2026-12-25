package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Timeframe;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs {@link SetupBacktest} for every index and horizon once a day on 5 years of daily prices.
 * The work runs on its own thread so it never holds up price polling or the screener.
 */
@Service
public class SetupBacktestService {

    private static final Logger log = LoggerFactory.getLogger(SetupBacktestService.class);

    /** What the page gets: status, when it ran, and the results by index and horizon. */
    public record Report(String status, Instant computedAt,
                         Map<IndexUniverse, Map<Horizon, SetupBacktest.Result>> results) {
    }

    private final MarketDataProvider provider;
    private final ConstituentService constituents;
    private final ScreenerProperties props;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "setup-backtest");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile Report report = new Report("running", null, Map.of());

    public SetupBacktestService(MarketDataProvider provider, ConstituentService constituents, ScreenerProperties props) {
        this.provider = provider;
        this.constituents = constituents;
        this.props = props;
    }

    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }

    public Report report() {
        return report;
    }

    /** Daily; the first run waits a little so start-up (prices, screener) goes first. */
    @Scheduled(fixedDelayString = "${backtest.refresh-interval:86400000}",
            initialDelayString = "${backtest.initial-delay:20000}")
    public void schedule() {
        worker.submit(this::refresh);
    }

    void refresh() {
        if (!running.compareAndSet(false, true)) return;
        long started = System.currentTimeMillis();
        try {
            Map<IndexUniverse, Map<Horizon, SetupBacktest.Result>> results = new EnumMap<>(IndexUniverse.class);
            for (IndexUniverse u : IndexUniverse.values()) {
                Map<String, List<Candle>> history = new HashMap<>();
                Map<String, ConstituentService.Constituent> info = new HashMap<>();
                for (ConstituentService.Constituent c : constituents.constituents(u)) {
                    Instrument instrument = new Instrument(Exchange.NSE, c.symbol());
                    info.put(instrument.key(), c);
                    try {
                        List<Candle> candles = provider.history(instrument, Timeframe.Y5_DAILY);
                        if (!candles.isEmpty()) history.put(instrument.key(), candles);
                    } catch (RuntimeException e) {
                        log.warn("Backtest skipped {}: {}", instrument.key(), e.getMessage());
                    }
                    Thread.sleep(200);
                }
                Map<Horizon, SetupBacktest.Result> byHorizon = new EnumMap<>(Horizon.class);
                for (Horizon h : Horizon.values()) {
                    SetupBacktest.Result r = SetupBacktest.run(u, h, history, info, props.picks());
                    byHorizon.put(h, r);
                    log.info("Setup backtest {} {}: {} overall, by setup {}", u, h, r.overall(), r.bySetup());
                }
                results.put(u, byHorizon);
            }
            report = new Report("ready", Instant.now(), results);
            log.info("Setup backtest finished in {} s", (System.currentTimeMillis() - started) / 1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.warn("Setup backtest failed: {}", e.toString());
            if (report.computedAt() == null) report = new Report("unavailable", null, Map.of());
        } finally {
            running.set(false);
        }
    }
}
