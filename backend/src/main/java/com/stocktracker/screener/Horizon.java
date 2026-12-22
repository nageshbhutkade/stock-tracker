package com.stocktracker.screener;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * How long you plan to hold, and the rules the screener uses for that hold.
 * Weekly leans on the short-term trend (20/50-day), monthly on the longer one (50/200-day).
 */
public enum Horizon {

    WEEKLY(3, 1.5, 2, 5, 20, 5,
            List.of(
                    "Short-term uptrend: price above its 20-day average, 20-day above 50-day",
                    "Not overbought: RSI 14 between 45 and 65",
                    "Positive 1-month return",
                    "Ranked by 1-month return per unit of risk, past 3%-in-a-week hit rate, small 1-month drawdown and low volatility",
                    "Target +3%, stop-loss about 1.5× the daily range (ATR) below the price, held about 1 week")) {
        @Override
        boolean passes(StockAnalysis a, double maxVolatility) {
            return a.price() > a.sma20() && a.sma20() > a.sma50() && a.rsi14() >= 45 && a.rsi14() <= 65
                    && a.volatility() < maxVolatility && a.return1m() > 0;
        }

        @Override
        List<ToDoubleFunction<StockAnalysis>> rankBy() {
            return List.of(a -> -a.return1m() / a.volatility(), a -> -a.hitRateWeek(),
                    StockAnalysis::maxDrawdown1m, StockAnalysis::volatility);
        }

        @Override
        double hitRate(StockAnalysis a) {
            return a.hitRateWeek();
        }

        @Override
        double drawdown(StockAnalysis a) {
            return a.maxDrawdown1m();
        }
    },

    MONTHLY(6, 2, 3, 8, 20, 10,
            List.of(
                    "Uptrend: price above its 50-day average, 50-day above 200-day",
                    "Not overbought: RSI 14 between 40 and 68",
                    "Positive 6-month return",
                    "Ranked by 6-month return per unit of risk, past 5%-in-a-month hit rate, small drawdowns and low volatility",
                    "Target +6%, stop-loss about 2× the daily range (ATR) below the price, held about 1 month")) {
        @Override
        boolean passes(StockAnalysis a, double maxVolatility) {
            return a.price() > a.sma50() && a.sma50() > a.sma200() && a.rsi14() >= 40 && a.rsi14() <= 68
                    && a.volatility() < maxVolatility && a.return6m() > 0;
        }

        @Override
        List<ToDoubleFunction<StockAnalysis>> rankBy() {
            return List.of(a -> -a.return6m() / a.volatility(), a -> -a.hitRateMonth(),
                    StockAnalysis::maxDrawdown6m, StockAnalysis::volatility);
        }

        @Override
        double hitRate(StockAnalysis a) {
            return a.hitRateMonth();
        }

        @Override
        double drawdown(StockAnalysis a) {
            return a.maxDrawdown6m();
        }
    };

    /** Target gain, % above the price. */
    final double targetPct;
    /** Stop-loss distance in ATRs, kept between minStopPct and maxStopPct below the price. */
    final double stopAtr;
    final double minStopPct;
    final double maxStopPct;
    /** "Low" risk needs volatility under this and a drawdown under lowRiskDrawdown. */
    final double lowRiskVolatility;
    final double lowRiskDrawdown;
    final List<String> criteria;

    Horizon(double targetPct, double stopAtr, double minStopPct, double maxStopPct,
            double lowRiskVolatility, double lowRiskDrawdown, List<String> criteria) {
        this.targetPct = targetPct;
        this.stopAtr = stopAtr;
        this.minStopPct = minStopPct;
        this.maxStopPct = maxStopPct;
        this.lowRiskVolatility = lowRiskVolatility;
        this.lowRiskDrawdown = lowRiskDrawdown;
        this.criteria = criteria;
    }

    /** The horizon's trend, momentum and return checks, with the index's volatility limit. */
    abstract boolean passes(StockAnalysis a, double maxVolatility);

    /** Measures to rank by; lower is better for each. */
    abstract List<ToDoubleFunction<StockAnalysis>> rankBy();

    abstract double hitRate(StockAnalysis a);

    abstract double drawdown(StockAnalysis a);
}
