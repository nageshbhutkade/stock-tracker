package com.stocktracker.screener;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwingSetupTest {

    /**
     * A stock at ₹100 in an uptrend. Only the fields the swing plan reads matter; the rest are neutral.
     */
    private static StockAnalysis stock(double price, double sma20, double high20, double low3, double swingLow10,
                                       double volumeRatio, double rsi, double rsiPrev, double rsiMin5) {
        return new StockAnalysis(price, 0, 2, 5, 10, 20, 2, 5, rsi, sma20, sma20 * 0.97, sma20 * 0.9,
                2, 30, 20, swingLow10, swingLow10 * 0.98, high20, high20 * 1.02, low3, volumeRatio, rsiPrev, rsiMin5);
    }

    @Test
    void breakoutNeedsANewHighAndHeavyVolume() {
        SwingSetup p = SwingSetup.plan(Horizon.WEEKLY, stock(100, 95, 98, 97, 94, 2.0, 62, 58, 55));

        assertThat(p.setup()).isEqualTo(SwingSetup.Setup.BREAKOUT);
        assertThat(p.buyLow()).isEqualTo(98.0);
        assertThat(p.buyHigh()).isCloseTo(98 * 1.015, within(1e-9));
        assertThat(p.reason()).contains("2.0× normal volume");

        // Same new high on ordinary volume is not a breakout.
        assertThat(SwingSetup.plan(Horizon.WEEKLY, stock(100, 95, 98, 97, 94, 1.1, 62, 58, 55)).setup())
                .isNotEqualTo(SwingSetup.Setup.BREAKOUT);
    }

    @Test
    void pullbackIsADipToTheAverageThatHolds() {
        SwingSetup p = SwingSetup.plan(Horizon.WEEKLY, stock(100, 99.5, 104, 99.8, 98, 1.0, 52, 50, 48));

        assertThat(p.setup()).isEqualTo(SwingSetup.Setup.PULLBACK);
        assertThat(p.buyLow()).isCloseTo(99.5 * 0.995, within(1e-9));
        assertThat(p.buyHigh()).isCloseTo(99.5 * 1.015, within(1e-9));
    }

    @Test
    void rsiBounceIsATurnUpFromBelow45() {
        SwingSetup p = SwingSetup.plan(Horizon.WEEKLY, stock(100, 95, 104, 98, 96, 1.0, 48, 44, 41));

        assertThat(p.setup()).isEqualTo(SwingSetup.Setup.RSI_BOUNCE);
        assertThat(p.buyLow()).isCloseTo(99, within(1e-9));
        assertThat(p.buyHigh()).isCloseTo(101, within(1e-9));
    }

    @Test
    void otherwiseWaitForAPullbackToTheAverage() {
        SwingSetup p = SwingSetup.plan(Horizon.WEEKLY, stock(100, 95, 104, 98, 96, 1.0, 58, 57, 55));

        assertThat(p.setup()).isEqualTo(SwingSetup.Setup.WAIT);
        assertThat(p.buyHigh()).isLessThan(100.0);
        assertThat(p.rewardToRisk(100)).isLessThan(2.0); // buying now, above the zone, is a worse trade
    }

    @Test
    void stopGoesBelowTheSwingLowAndTargetIsTwiceTheRisk() {
        // Pullback zone 99.0-101.0 (entry 100), swing low 97, ATR 2: stop = 97 - 0.5 = 96.5.
        SwingSetup p = SwingSetup.plan(Horizon.WEEKLY, stock(100, 99.5, 104, 99.8, 97, 1.0, 52, 50, 48));

        double entry = p.entry();
        assertThat(p.stopLoss()).isCloseTo(97 - 0.25 * 2, within(1e-9));
        assertThat(p.target()).isCloseTo(entry + 2 * (entry - p.stopLoss()), within(1e-9));
        assertThat(p.rewardToRisk(entry)).isCloseTo(2.0, within(1e-9));
        assertThat(p.stopCapped()).isFalse();
    }

    @Test
    void stopDistanceIsKeptBetweenTheLimits() {
        // Swing low right under the zone: the stop is pushed to the 1.5% minimum.
        SwingSetup tight = SwingSetup.plan(Horizon.WEEKLY, stock(100, 99.5, 104, 99.8, 99.4, 1.0, 52, 50, 48));
        assertThat(1 - tight.stopLoss() / tight.entry()).isCloseTo(0.015, within(1e-9));

        // Swing low far below: the stop is capped at the 6% maximum and flagged.
        SwingSetup wide = SwingSetup.plan(Horizon.WEEKLY, stock(100, 99.5, 104, 99.8, 85, 1.0, 52, 50, 48));
        assertThat(1 - wide.stopLoss() / wide.entry()).isCloseTo(0.06, within(1e-9));
        assertThat(wide.stopCapped()).isTrue();
    }

    @Test
    void monthlyUsesTheLongerBreakoutAndWiderStopLimits() {
        // Swing low 20 days back is 0.98 × the 10-day one in the helper; the 50-day high is 1.02 × the 20-day high.
        StockAnalysis dip = stock(100, 99.5, 104, 99.8, 90, 1.0, 52, 50, 48);
        SwingSetup p = SwingSetup.plan(Horizon.MONTHLY, dip);
        assertThat(p.setup()).isEqualTo(SwingSetup.Setup.PULLBACK);
        assertThat(p.buyLow()).isCloseTo(99.5 * 0.995, within(1e-9));
        assertThat(1 - p.stopLoss() / p.entry()).isCloseTo(0.10, within(1e-9)); // capped at the monthly 10%
        assertThat(p.stopCapped()).isTrue();

        // Above the 20-day high but not the 50-day one: a weekly breakout only.
        StockAnalysis newHigh = stock(105, 99.5, 104, 103, 98, 2.0, 62, 58, 55);
        assertThat(SwingSetup.plan(Horizon.WEEKLY, newHigh).setup()).isEqualTo(SwingSetup.Setup.BREAKOUT);
        assertThat(SwingSetup.plan(Horizon.MONTHLY, newHigh).setup()).isNotEqualTo(SwingSetup.Setup.BREAKOUT);
    }
}
