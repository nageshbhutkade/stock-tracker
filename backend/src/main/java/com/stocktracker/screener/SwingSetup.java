package com.stocktracker.screener;

/**
 * Swing-trade plan for a picked stock: which entry setup it shows, where to buy, where the stop goes
 * and where to take profit.
 *
 * <ul>
 *   <li><b>Breakout:</b> closed above its recent high (20 days weekly, 50 days monthly) on at least 1.5×
 *       normal volume. Buy zone: just above the old high, which often acts as support on a retest.</li>
 *   <li><b>Pullback:</b> dipped to its 20-day average in the last 3 days and is holding it. Buy zone:
 *       around the average. (The 50-day average is too far below a strong trend to be a practical entry.)</li>
 *   <li><b>RSI bounce:</b> RSI 14 fell below 45 in the last few days and is now back above 45 and rising.
 *       Buy zone: around today's price.</li>
 *   <li><b>Wait:</b> none of these yet. The buy zone shows where a pullback to the average would be.</li>
 * </ul>
 *
 * The stop goes a quarter of the daily range (ATR) below the recent swing low (10 days weekly, 20 days
 * monthly), kept between a minimum and maximum distance. The target is the entry plus twice the risk,
 * so every plan is 2:1 reward to risk from the middle of the buy zone.
 */
record SwingSetup(Setup setup, double buyLow, double buyHigh, double stopLoss, double target, boolean stopCapped,
                  String reason) {

    enum Setup { BREAKOUT, PULLBACK, RSI_BOUNCE, WAIT }

    static final double REWARD_MULTIPLE = 2;
    static final double BREAKOUT_VOLUME = 1.5;

    /** Middle of the buy zone: the entry the stop and target are planned from. */
    double entry() {
        return (buyLow + buyHigh) / 2;
    }

    /** Reward to risk if bought at {@code price}: below 2 when the price has run above the zone. */
    double rewardToRisk(double price) {
        return price <= stopLoss ? 0 : Math.max(0, (target - price) / (price - stopLoss));
    }

    static SwingSetup plan(Horizon h, StockAnalysis a) {
        boolean weekly = h == Horizon.WEEKLY;
        double average = a.sma20();
        double recentHigh = weekly ? a.high20() : a.high50();
        double swingLow = weekly ? a.swingLow10() : a.swingLow20();
        double minRisk = weekly ? 1.5 : 2.5;
        double maxRisk = weekly ? 6 : 10;
        String avgName = "20-day";
        String highName = weekly ? "20-day" : "50-day";
        double price = a.price();

        Setup setup;
        double low;
        double high;
        String reason;
        if (price > recentHigh && a.volumeRatio() >= BREAKOUT_VOLUME) {
            setup = Setup.BREAKOUT;
            low = recentHigh;
            high = recentHigh * 1.015;
            reason = String.format("Breakout: closed above its %s high of ₹%.0f on %.1f× normal volume",
                    highName, recentHigh, a.volumeRatio());
        } else if (a.low3() <= average * 1.01 && price >= average * 0.99) {
            setup = Setup.PULLBACK;
            low = average * 0.995;
            high = average * 1.015;
            reason = String.format("Pullback: dipped to its %s average (₹%.0f) and is holding above it",
                    avgName, average);
        } else if (a.rsiMin5() < 45 && a.rsi14() >= 45 && a.rsi14() > a.rsiPrev()) {
            setup = Setup.RSI_BOUNCE;
            low = price * 0.99;
            high = price * 1.01;
            reason = String.format("RSI bounce: RSI fell to %.0f this week and has turned up to %.0f",
                    a.rsiMin5(), a.rsi14());
        } else {
            setup = Setup.WAIT;
            low = average * 0.995;
            high = average * 1.015;
            reason = String.format("No entry setup yet: wait for a pullback towards its %s average (₹%.0f)",
                    avgName, average);
        }

        double entry = (low + high) / 2;
        double stop = Math.min(swingLow, low) - 0.25 * a.atr14();
        boolean capped = false;
        if (stop > entry * (1 - minRisk / 100)) {
            stop = entry * (1 - minRisk / 100);
        } else if (stop < entry * (1 - maxRisk / 100)) {
            stop = entry * (1 - maxRisk / 100);
            capped = true;
        }
        double target = entry + REWARD_MULTIPLE * (entry - stop);
        return new SwingSetup(setup, low, high, stop, target, capped, reason);
    }
}
