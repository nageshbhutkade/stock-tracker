package com.stocktracker.screener;

import com.stocktracker.live.MarketHours;
import com.stocktracker.marketdata.Candle;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Timeframe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The dashboard's live track record. After the market closes, every pick that is "ready to buy" (a real setup,
 * closing inside its buy zone, in an up market) is recorded once. A daily update then follows each one with the
 * backtest's rules: buy at the next open, sell at the stop, the target or the holding limit.
 */
@Service
public class PaperTradeService {

    private static final Logger log = LoggerFactory.getLogger(PaperTradeService.class);
    private static final Set<PaperTrade.Status> ACTIVE = EnumSet.of(PaperTrade.Status.WAITING, PaperTrade.Status.OPEN);

    /**
     * Totals over closed trades: win rate and averages are after costs. Open, waiting and missed trades are
     * counted separately.
     */
    public record Summary(int closed, double winRate, double avgR, double avgReturnPct, int open, int waiting,
                          int missed) {
    }

    public record Report(Summary summary, List<PaperTrade> trades) {
    }

    private final PaperTradeRepository repository;
    private final MarketDataProvider provider;

    public PaperTradeService(PaperTradeRepository repository, MarketDataProvider provider) {
        this.repository = repository;
        this.provider = provider;
    }

    /** Called after each screener scan. Records only when today's daily bar is final and the market is up. */
    void onScan(IndexUniverse u, Horizon h, List<ScreenerService.Pick> picks, boolean marketUp, Map<String, Long> lastBar) {
        if (!marketUp || MarketHours.isOpen(ZonedDateTime.now())) return;
        for (ScreenerService.Pick p : picks) {
            if (!readyToBuy(p) || !lastBar.containsKey(p.key())) continue;
            LocalDate day = day(lastBar.get(p.key()));
            if (repository.existsByUniverseAndHorizonAndInstrumentKeyAndSignalDay(u, h, p.key(), day)
                    || repository.existsByUniverseAndHorizonAndInstrumentKeyAndStatusIn(u, h, p.key(), ACTIVE)) {
                continue;
            }
            try {
                repository.save(new PaperTrade(u, h, p, day));
                log.info("Paper trade recorded: {} {} {} {} on {}", u, h, p.symbol(), p.setup(), day);
            } catch (DataIntegrityViolationException e) {
                // Another scan recorded it at the same moment.
            }
        }
    }

    static boolean readyToBuy(ScreenerService.Pick p) {
        return p.setup() != SwingSetup.Setup.WAIT && p.price() >= p.buyLow() && p.price() <= p.buyHigh();
    }

    /** Brings waiting and open trades up to date once the day's bars are final. */
    @Scheduled(fixedDelayString = "${papertrade.refresh-interval:1800000}",
            initialDelayString = "${papertrade.initial-delay:60000}")
    public void update() {
        if (MarketHours.isOpen(ZonedDateTime.now())) return;
        for (PaperTrade t : repository.findByStatusIn(ACTIVE)) {
            try {
                List<Candle> after = provider.history(instrument(t.getInstrumentKey()), Timeframe.M6).stream()
                        .filter(c -> c.close() != null && day(c.time()).isAfter(t.getSignalDay()))
                        .toList();
                SetupBacktest.Progress g = SetupBacktest.follow(t.getBuyHigh(), t.getStopLoss(), t.getTarget(), after,
                        SetupBacktest.maxHoldDays(t.getHorizon()));
                LocalDate first = after.isEmpty() ? null : day(after.get(0).time());
                LocalDate last = g.days() == 0 ? null : day(after.get(g.days() - 1).time());
                t.apply(g, first, last);
                repository.save(t);
            } catch (RuntimeException e) {
                log.warn("Paper trade update skipped for {}: {}", t.getSymbol(), e.getMessage());
            }
        }
    }

    public Report report() {
        List<PaperTrade> all = repository.findAllByOrderBySignalDayDescIdDesc();
        List<PaperTrade> closed = all.stream().filter(PaperTrade::closed).toList();
        double wins = closed.stream().filter(t -> t.getResultR() > 0).count();
        Summary s = new Summary(closed.size(),
                closed.isEmpty() ? 0 : r1(wins * 100 / closed.size()),
                r2(closed.stream().mapToDouble(PaperTrade::getResultR).average().orElse(0)),
                r2(closed.stream().mapToDouble(PaperTrade::getReturnPct).average().orElse(0)),
                count(all, PaperTrade.Status.OPEN), count(all, PaperTrade.Status.WAITING),
                count(all, PaperTrade.Status.MISSED));
        return new Report(s, all.stream().limit(100).toList());
    }

    private static int count(List<PaperTrade> all, PaperTrade.Status status) {
        return (int) all.stream().filter(t -> t.getStatus() == status).count();
    }

    static LocalDate day(long epochSecond) {
        return Instant.ofEpochSecond(epochSecond).atZone(MarketHours.IST).toLocalDate();
    }

    private static Instrument instrument(String key) {
        int colon = key.indexOf(':');
        return new Instrument(Exchange.valueOf(key.substring(0, colon)), key.substring(colon + 1));
    }

    private static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
