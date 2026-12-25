package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Replays the dashboard's swing setups over past prices and counts how the trades ended.
 *
 * <p>For every past trading day it analyses each stock using only the bars up to that day, ranks them
 * with the live rules ({@link ScreenerService#rank}) and takes the picks that were "ready to buy": a real
 * setup (not Wait) with the close inside the buy zone. Each such trade:
 * <ul>
 *   <li>buys at the next day's open, skipping it if the open gaps more than 1% above the zone or is at or
 *       below the stop;</li>
 *   <li>sells at the stop-loss, the target or the close of the last day of the holding limit, whichever comes
 *       first. On a day that touches both, the stop is assumed to come first, and a gap through either level
 *       fills at the open;</li>
 *   <li>pays {@link #COST_PCT} for brokerage, taxes and slippage.</li>
 * </ul>
 * A stock already in a trade is not bought again until that trade ends.
 *
 * <p>Results are in "R": the gain or loss as a multiple of the planned risk (entry minus stop). A 2:1 plan
 * that hits its target makes about +2R, a stopped trade about -1R. Average R above 0 means the setup made
 * money over many trades.
 *
 * <p>Caveat: it uses today's index members, so stocks that dropped out of the index are missing
 * (survivorship bias), which flatters the results somewhat.
 */
final class SetupBacktest {

    /** Round-trip cost per trade, %. */
    static final double COST_PCT = 0.25;

    /**
     * How a group of trades ended. Rates are % of trades; returns are averages per trade, after costs.
     *
     * @param avgBenchmarkPct average move of all the index's stocks over the same days as each trade (no costs):
     *                        what simply holding the index would have made in that time
     */
    record Stats(int trades, double winRate, double targetRate, double stopRate, double timeoutRate, double avgR,
                 double avgReturnPct, double avgBenchmarkPct, double avgDays) {

        static final Stats EMPTY = new Stats(0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /**
     * @param marketUp   trades signalled while at least {@link #MARKET_BREADTH}% of the index was above its
     *                   200-day average: the only check that improved results on past data
     * @param marketWeak trades signalled in a weaker market
     */
    record Result(IndexUniverse universe, Horizon horizon, String from, String to, int maxHoldDays, Stats overall,
                  Stats marketUp, Stats marketWeak, Map<SwingSetup.Setup, Stats> bySetup) {
    }

    /** % of the index's stocks that must be above their 200-day average for the market to count as up. */
    static final double MARKET_BREADTH = 60;

    /** % of stocks above their 200-day average. */
    static double breadth(java.util.Collection<StockAnalysis> all) {
        if (all.isEmpty()) return 0;
        return all.stream().filter(a -> a.price() > a.sma200()).count() * 100.0 / all.size();
    }

    enum Exit { TARGET, STOP, TIME }

    record Trade(String key, SwingSetup.Setup setup, long day, double r, double returnPct, Exit exit, int days,
                 double benchmarkPct, boolean marketUp) {

        Trade with(double benchmark, boolean up) {
            return new Trade(key, setup, day, r, returnPct, exit, days, benchmark, up);
        }
    }

    private record Bars(List<Candle> candles, long[] days) {
    }

    private SetupBacktest() {
    }

    /** Trading days a trade may be held before it is closed at the day's close. */
    static int maxHoldDays(Horizon h) {
        return h == Horizon.WEEKLY ? 10 : 25;
    }

    static Result run(IndexUniverse u, Horizon h, Map<String, List<Candle>> history,
                      Map<String, ConstituentService.Constituent> info, int limit) {
        List<Trade> trades = trades(u, h, history, info, limit);
        Map<SwingSetup.Setup, List<Trade>> grouped = new EnumMap<>(SwingSetup.Setup.class);
        for (Trade t : trades) grouped.computeIfAbsent(t.setup(), s -> new ArrayList<>()).add(t);
        Map<SwingSetup.Setup, Stats> bySetup = new EnumMap<>(SwingSetup.Setup.class);
        for (SwingSetup.Setup s : SwingSetup.Setup.values()) {
            if (s != SwingSetup.Setup.WAIT) bySetup.put(s, stats(grouped.getOrDefault(s, List.of())));
        }
        long first = trades.stream().mapToLong(Trade::day).min().orElse(0);
        long last = trades.stream().mapToLong(Trade::day).max().orElse(0);
        return new Result(u, h, trades.isEmpty() ? null : LocalDate.ofEpochDay(first).toString(),
                trades.isEmpty() ? null : LocalDate.ofEpochDay(last).toString(), maxHoldDays(h), stats(trades),
                stats(trades.stream().filter(Trade::marketUp).toList()),
                stats(trades.stream().filter(t -> !t.marketUp()).toList()), bySetup);
    }

    /** Every trade the dashboard would have suggested, in date order. Package-private for tests. */
    static List<Trade> trades(IndexUniverse u, Horizon h, Map<String, List<Candle>> history,
                              Map<String, ConstituentService.Constituent> info, int limit) {
        Map<String, Bars> data = new HashMap<>();
        TreeSet<Long> all = new TreeSet<>();
        history.forEach((key, candles) -> {
            List<Candle> clean = candles.stream().filter(c -> c.close() != null && c.close().signum() > 0).toList();
            long[] days = new long[clean.size()];
            for (int i = 0; i < days.length; i++) {
                days[i] = Math.floorDiv(clean.get(i).time() + 19_800, 86_400); // IST calendar day
                all.add(days[i]);
            }
            data.put(key, new Bars(clean, days));
        });

        int hold = maxHoldDays(h);
        Map<String, Long> busyUntil = new HashMap<>();
        List<Trade> trades = new ArrayList<>();
        for (long day : all) {
            Map<String, StockAnalysis> analysed = new HashMap<>();
            Map<String, Integer> index = new HashMap<>();
            for (Map.Entry<String, Bars> e : data.entrySet()) {
                int i = Arrays.binarySearch(e.getValue().days(), day);
                if (i < StockAnalysis.MIN_BARS - 1) continue;
                StockAnalysis a = StockAnalysis.of(e.getValue().candles().subList(0, i + 1));
                if (a != null) {
                    analysed.put(e.getKey(), a);
                    index.put(e.getKey(), i);
                }
            }
            if (analysed.isEmpty()) continue;
            boolean marketUp = breadth(analysed.values()) >= MARKET_BREADTH;

            for (ScreenerService.Pick p : ScreenerService.rank(u, h, analysed, info, limit)) {
                if (p.setup() == SwingSetup.Setup.WAIT) continue;
                if (p.price() < p.buyLow() || p.price() > p.buyHigh()) continue;
                if (busyUntil.getOrDefault(p.key(), Long.MIN_VALUE) >= day) continue;
                Bars b = data.get(p.key());
                Trade t = simulate(p, b.candles(), index.get(p.key()), hold, day);
                if (t == null) continue;
                int i = index.get(p.key());
                long entryDay = b.days()[i + 1];
                long exitDay = b.days()[i + t.days()];
                trades.add(t.with(benchmark(data, entryDay, exitDay), marketUp));
                busyUntil.put(p.key(), exitDay);
            }
        }
        return trades;
    }

    /** Average % move of every stock from the open of {@code entryDay} to the close of {@code exitDay}. */
    private static double benchmark(Map<String, Bars> data, long entryDay, long exitDay) {
        double sum = 0;
        int n = 0;
        for (Bars b : data.values()) {
            int from = Arrays.binarySearch(b.days(), entryDay);
            int to = Arrays.binarySearch(b.days(), exitDay);
            if (from < 0 || to < 0) continue;
            sum += (close(b.candles().get(to)) / open(b.candles().get(from)) - 1) * 100;
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** Where a planned trade stands, given the bars that came after its signal day. */
    enum State { WAITING, MISSED, OPEN, CLOSED }

    /**
     * @param entry     buy price (the first bar's open), 0 while WAITING or MISSED
     * @param exitPrice sell price when CLOSED, otherwise the latest close
     * @param exit      why it closed; null unless CLOSED
     * @param days      trading days held so far
     */
    record Progress(State state, double entry, double exitPrice, Exit exit, int days) {
    }

    /**
     * Follows a plan through the bars after its signal day with the backtest's rules: buy at the first open
     * unless it gaps more than 1% above the zone or at/below the stop; then the stop, the target or the
     * close of day {@code hold}. Shared by the backtest and the live paper-trading record.
     */
    static Progress follow(double buyHigh, double stop, double target, List<Candle> after, int hold) {
        if (after.isEmpty()) return new Progress(State.WAITING, 0, 0, null, 0);
        double entry = open(after.get(0));
        if (entry > buyHigh * 1.01 || entry <= stop) return new Progress(State.MISSED, 0, 0, null, 0);

        int limit = Math.min(hold, after.size());
        for (int d = 0; d < limit; d++) {
            Candle c = after.get(d);
            double open = d == 0 ? entry : open(c);
            double low = c.low() != null ? Math.min(c.low().doubleValue(), open) : Math.min(close(c), open);
            double high = c.high() != null ? Math.max(c.high().doubleValue(), open) : Math.max(close(c), open);
            if (open <= stop) return new Progress(State.CLOSED, entry, open, Exit.STOP, d + 1);
            if (open >= target) return new Progress(State.CLOSED, entry, open, Exit.TARGET, d + 1);
            if (low <= stop) return new Progress(State.CLOSED, entry, stop, Exit.STOP, d + 1);
            if (high >= target) return new Progress(State.CLOSED, entry, target, Exit.TARGET, d + 1);
        }
        double last = close(after.get(limit - 1));
        if (after.size() >= hold) return new Progress(State.CLOSED, entry, last, Exit.TIME, hold);
        return new Progress(State.OPEN, entry, last, null, limit);
    }

    /** Return in R (multiples of the planned risk) after costs. */
    static double r(double entry, double exit, double stop) {
        return (exit - entry - entry * COST_PCT / 100) / (entry - stop);
    }

    /** % return after costs. */
    static double returnPct(double entry, double exit) {
        return (exit / entry - 1) * 100 - COST_PCT;
    }

    /** Buy at the open after bar {@code i}; null when the trade can't be entered or the history runs out. */
    static Trade simulate(ScreenerService.Pick p, List<Candle> bars, int i, int hold, long day) {
        if (i + 1 + hold > bars.size()) return null; // not enough future bars to judge it
        Progress g = follow(p.buyHigh(), p.stopLoss(), p.target(), bars.subList(i + 1, i + 1 + hold), hold);
        if (g.state() != State.CLOSED) return null;
        return new Trade(p.key(), p.setup(), day, r(g.entry(), g.exitPrice(), p.stopLoss()),
                returnPct(g.entry(), g.exitPrice()), g.exit(), g.days(), 0, false);
    }

    static Stats stats(List<Trade> trades) {
        if (trades.isEmpty()) return Stats.EMPTY;
        int n = trades.size();
        double wins = trades.stream().filter(t -> t.r() > 0).count();
        double targets = trades.stream().filter(t -> t.exit() == Exit.TARGET).count();
        double stops = trades.stream().filter(t -> t.exit() == Exit.STOP).count();
        double times = trades.stream().filter(t -> t.exit() == Exit.TIME).count();
        return new Stats(n, r1(wins * 100 / n), r1(targets * 100 / n), r1(stops * 100 / n), r1(times * 100 / n),
                r2(trades.stream().mapToDouble(Trade::r).average().orElse(0)),
                r2(trades.stream().mapToDouble(Trade::returnPct).average().orElse(0)),
                r2(trades.stream().mapToDouble(Trade::benchmarkPct).average().orElse(0)),
                r1(trades.stream().mapToInt(Trade::days).average().orElse(0)));
    }

    private static double open(Candle c) {
        return c.open() != null && c.open().signum() > 0 ? c.open().doubleValue() : close(c);
    }

    private static double close(Candle c) {
        return c.close().doubleValue();
    }

    private static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
