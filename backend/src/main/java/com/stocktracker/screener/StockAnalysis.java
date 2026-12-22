package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;

import java.util.ArrayList;
import java.util.List;

/**
 * Risk and trend numbers for one stock, computed from daily bars (oldest first).
 * Pure maths, no I/O, so it is easy to test.
 *
 * @param price          latest close
 * @param change1d       % change from the previous close
 * @param return1m       % change over ~21 trading days
 * @param return3m       % change over ~63 trading days
 * @param return6m       % change over ~126 trading days
 * @param volatility     annualised % volatility of daily returns over the last 60 days
 * @param maxDrawdown1m  worst peak-to-trough fall in the last 21 days, as a positive %
 * @param maxDrawdown6m  worst peak-to-trough fall in the last 126 days, as a positive %
 * @param rsi14          Wilder RSI, 0-100
 * @param sma20          20-day simple moving average
 * @param sma50          50-day simple moving average
 * @param sma200         200-day simple moving average
 * @param atr14          average true range over 14 days, in rupees
 * @param hitRateWeek    % of past start days (last ~2 years) where the close 5 trading days later was 3%+ higher
 * @param hitRateMonth   % of past start days where the close 21 trading days later was 5%+ higher
 */
public record StockAnalysis(
        double price, double change1d, double return1m, double return3m, double return6m, double volatility,
        double maxDrawdown1m, double maxDrawdown6m, double rsi14, double sma20, double sma50, double sma200,
        double atr14, double hitRateWeek, double hitRateMonth) {

    /** Fewest bars needed: 200-day average plus room for hit-rate windows. */
    public static final int MIN_BARS = 220;

    /** Returns null when there isn't enough history. */
    public static StockAnalysis of(List<Candle> candles) {
        List<Candle> bars = new ArrayList<>();
        for (Candle c : candles) {
            if (c.close() != null && c.close().signum() > 0) bars.add(c);
        }
        if (bars.size() < MIN_BARS) return null;
        double[] close = bars.stream().mapToDouble(c -> c.close().doubleValue()).toArray();
        int n = close.length;
        double last = close[n - 1];

        return new StockAnalysis(
                last,
                pct(last, close[n - 2]),
                pct(last, close[n - 1 - 21]),
                pct(last, close[n - 1 - 63]),
                pct(last, close[n - 1 - 126]),
                volatility(close, 60),
                maxDrawdown(close, 21),
                maxDrawdown(close, 126),
                rsi(close, 14),
                mean(close, n - 20, n),
                mean(close, n - 50, n),
                mean(close, n - 200, n),
                atr(bars, 14),
                hitRate(close, 5, 0.03),
                hitRate(close, 21, 0.05));
    }

    static double pct(double now, double before) {
        return (now / before - 1) * 100;
    }

    static double mean(double[] v, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i++) sum += v[i];
        return sum / (to - from);
    }

    static double volatility(double[] close, int days) {
        int n = close.length;
        double[] r = new double[days];
        for (int i = 0; i < days; i++) r[i] = Math.log(close[n - days + i] / close[n - days + i - 1]);
        double m = 0;
        for (double x : r) m += x;
        m /= days;
        double var = 0;
        for (double x : r) var += (x - m) * (x - m);
        return Math.sqrt(var / (days - 1)) * Math.sqrt(252) * 100;
    }

    static double maxDrawdown(double[] close, int days) {
        double peak = 0;
        double worst = 0;
        for (int i = close.length - days; i < close.length; i++) {
            peak = Math.max(peak, close[i]);
            worst = Math.max(worst, (peak - close[i]) / peak);
        }
        return worst * 100;
    }

    static double rsi(double[] close, int period) {
        double gain = 0;
        double loss = 0;
        for (int i = 1; i <= period; i++) {
            double d = close[i] - close[i - 1];
            if (d > 0) gain += d;
            else loss -= d;
        }
        gain /= period;
        loss /= period;
        for (int i = period + 1; i < close.length; i++) {
            double d = close[i] - close[i - 1];
            gain = (gain * (period - 1) + Math.max(d, 0)) / period;
            loss = (loss * (period - 1) + Math.max(-d, 0)) / period;
        }
        if (loss == 0) return gain == 0 ? 50 : 100;
        return 100 - 100 / (1 + gain / loss);
    }

    static double atr(List<Candle> bars, int period) {
        int n = bars.size();
        double sum = 0;
        for (int i = n - period; i < n; i++) {
            Candle c = bars.get(i);
            double prevClose = bars.get(i - 1).close().doubleValue();
            double high = c.high() != null ? c.high().doubleValue() : c.close().doubleValue();
            double low = c.low() != null ? c.low().doubleValue() : c.close().doubleValue();
            sum += Math.max(high - low, Math.max(Math.abs(high - prevClose), Math.abs(low - prevClose)));
        }
        return sum / period;
    }

    /** % of start days where the close `hold` days later was at least `gain` higher. */
    static double hitRate(double[] close, int hold, double gain) {
        int windows = 0;
        int hits = 0;
        for (int i = 0; i + hold < close.length; i++) {
            windows++;
            if (close[i + hold] >= close[i] * (1 + gain)) hits++;
        }
        return windows == 0 ? 0 : hits * 100.0 / windows;
    }
}
