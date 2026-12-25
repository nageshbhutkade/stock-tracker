package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SetupBacktestTest {

    private static Candle bar(double open, double high, double low, double close) {
        return new Candle(0, bd(open), bd(high), bd(low), bd(close), 1000L);
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    /** A pullback pick: buy zone 99-101, stop 96, target 108 (2:1 from an entry of 100). */
    private static ScreenerService.Pick pick() {
        return new ScreenerService.Pick(1, "NSE:X", "X", "X Ltd", null, 100, 0, 108, 96, 2, 1, 5, 20, 3, 50, 20,
                "Moderate", List.of(), SwingSetup.Setup.PULLBACK, 99, 101, false);
    }

    /** Signal bar at index 0, then the given bars, then flat filler so the holding window is full. */
    private static List<Candle> after(Candle... next) {
        List<Candle> bars = new ArrayList<>();
        bars.add(bar(100, 101, 99, 100));
        bars.addAll(List.of(next));
        while (bars.size() < 40) bars.add(bar(101, 101.5, 100.5, 101));
        return bars;
    }

    @Test
    void targetHitIsAboutPlusTwoR() {
        SetupBacktest.Trade t = SetupBacktest.simulate(pick(), after(bar(100, 103, 99.5, 102), bar(102, 108.5, 101, 108)),
                0, 10, 1);

        assertThat(t.exit()).isEqualTo(SetupBacktest.Exit.TARGET);
        assertThat(t.days()).isEqualTo(2);
        assertThat(t.r()).isCloseTo((108 - 100 - 0.25) / 4, within(1e-9));
        assertThat(t.returnPct()).isCloseTo(8 - 0.25, within(1e-9));
    }

    @Test
    void stopHitIsAboutMinusOneR() {
        SetupBacktest.Trade t = SetupBacktest.simulate(pick(), after(bar(100, 100.5, 95.5, 96.2)), 0, 10, 1);

        assertThat(t.exit()).isEqualTo(SetupBacktest.Exit.STOP);
        assertThat(t.r()).isCloseTo((96 - 100 - 0.25) / 4, within(1e-9));
    }

    @Test
    void aDayTouchingBothCountsAsTheStop() {
        SetupBacktest.Trade t = SetupBacktest.simulate(pick(), after(bar(100, 109, 95, 104)), 0, 10, 1);
        assertThat(t.exit()).isEqualTo(SetupBacktest.Exit.STOP);
    }

    @Test
    void aGapDownThroughTheStopFillsAtTheOpen() {
        SetupBacktest.Trade t = SetupBacktest.simulate(pick(), after(bar(100, 101, 99, 100), bar(93, 94, 92, 93)),
                0, 10, 1);
        assertThat(t.exit()).isEqualTo(SetupBacktest.Exit.STOP);
        assertThat(t.r()).isCloseTo((93 - 100 - 0.25) / 4, within(1e-9)); // worse than -1R
    }

    @Test
    void neitherLevelMeansSellingAtTheEndOfTheHold() {
        SetupBacktest.Trade t = SetupBacktest.simulate(pick(), after(), 0, 10, 1);
        assertThat(t.exit()).isEqualTo(SetupBacktest.Exit.TIME);
        assertThat(t.days()).isEqualTo(10);
        assertThat(t.returnPct()).isCloseTo(-0.25, within(1e-9)); // bought at 101, sold at 101, minus costs
    }

    @Test
    void skipsEntriesThatGapAwayOrRunOutOfHistory() {
        // Opens 3% above the top of the zone: too far to chase.
        assertThat(SetupBacktest.simulate(pick(), after(bar(104, 105, 103, 104)), 0, 10, 1)).isNull();
        // Opens below the stop.
        assertThat(SetupBacktest.simulate(pick(), after(bar(95, 96, 94, 95)), 0, 10, 1)).isNull();
        // Not enough bars left to see how it ends.
        assertThat(SetupBacktest.simulate(pick(), List.of(bar(100, 101, 99, 100), bar(100, 101, 99, 100)), 0, 10, 1))
                .isNull();
    }

    @Test
    void statsSummariseTheTrades() {
        List<SetupBacktest.Trade> trades = List.of(
                new SetupBacktest.Trade("A", SwingSetup.Setup.PULLBACK, 1, 2, 8, SetupBacktest.Exit.TARGET, 3, 1, true),
                new SetupBacktest.Trade("B", SwingSetup.Setup.PULLBACK, 2, -1, -4, SetupBacktest.Exit.STOP, 2, 1, true),
                new SetupBacktest.Trade("C", SwingSetup.Setup.PULLBACK, 3, -1, -4, SetupBacktest.Exit.STOP, 1, -1, true),
                new SetupBacktest.Trade("D", SwingSetup.Setup.PULLBACK, 4, 0.5, 2, SetupBacktest.Exit.TIME, 10, 3, true));
        SetupBacktest.Stats s = SetupBacktest.stats(trades);

        assertThat(s.trades()).isEqualTo(4);
        assertThat(s.winRate()).isEqualTo(50.0);
        assertThat(s.targetRate()).isEqualTo(25.0);
        assertThat(s.stopRate()).isEqualTo(50.0);
        assertThat(s.timeoutRate()).isEqualTo(25.0);
        assertThat(s.avgR()).isEqualTo(0.13); // (2 - 1 - 1 + 0.5) / 4 = 0.125
        assertThat(s.avgDays()).isEqualTo(4.0);
        assertThat(s.avgBenchmarkPct()).isEqualTo(1.0); // (1 + 1 - 1 + 3) / 4
        assertThat(SetupBacktest.stats(List.of())).isEqualTo(SetupBacktest.Stats.EMPTY);
    }

    @Test
    void followReportsTradesThatAreStillWaitingOrOpen() {
        assertThat(SetupBacktest.follow(101, 96, 108, List.of(), 10).state()).isEqualTo(SetupBacktest.State.WAITING);

        SetupBacktest.Progress open = SetupBacktest.follow(101, 96, 108,
                List.of(bar(100, 102, 99, 101), bar(101, 104, 100, 103)), 10);
        assertThat(open.state()).isEqualTo(SetupBacktest.State.OPEN);
        assertThat(open.entry()).isEqualTo(100.0);
        assertThat(open.exitPrice()).isEqualTo(103.0); // latest close
        assertThat(open.days()).isEqualTo(2);

        assertThat(SetupBacktest.follow(101, 96, 108, List.of(bar(104, 105, 103, 104)), 10).state())
                .isEqualTo(SetupBacktest.State.MISSED);
    }

    @Test
    void paperTradeStoresTheOutcome() {
        PaperTrade t = new PaperTrade(IndexUniverse.NIFTY50, Horizon.WEEKLY, pick(), java.time.LocalDate.of(2026, 12, 24));
        assertThat(t.getStatus()).isEqualTo(PaperTrade.Status.WAITING);
        assertThat(PaperTradeService.readyToBuy(pick())).isTrue(); // price 100 inside the 99-101 zone

        t.apply(SetupBacktest.follow(101, 96, 108, List.of(bar(100, 102, 99, 101)), 10),
                java.time.LocalDate.of(2026, 12, 25), java.time.LocalDate.of(2026, 12, 25));
        assertThat(t.getStatus()).isEqualTo(PaperTrade.Status.OPEN);
        assertThat(t.getReturnPct()).isCloseTo(0.75, within(1e-9)); // 100 -> 101, minus 0.25% costs

        t.apply(SetupBacktest.follow(101, 96, 108, List.of(bar(100, 102, 99, 101), bar(101, 109, 100, 108)), 10),
                java.time.LocalDate.of(2026, 12, 25), java.time.LocalDate.of(2026, 12, 28));
        assertThat(t.getStatus()).isEqualTo(PaperTrade.Status.TARGET);
        assertThat(t.getExitPrice()).isEqualTo(108.0);
        assertThat(t.getExitDay()).isEqualTo(java.time.LocalDate.of(2026, 12, 28));
        assertThat(t.getResultR()).isCloseTo((108 - 100 - 0.25) / 4, within(1e-9));
    }
}
