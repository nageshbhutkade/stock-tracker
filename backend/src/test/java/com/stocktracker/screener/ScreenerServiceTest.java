package com.stocktracker.screener;

import com.stocktracker.marketdata.Candle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ScreenerServiceTest {

    /** Daily bars following a price path, with a 1% high-low range. */
    private static List<Candle> bars(double[] closes) {
        List<Candle> out = new ArrayList<>();
        for (int i = 0; i < closes.length; i++) {
            double c = closes[i];
            out.add(new Candle(i * 86_400L, bd(c), bd(c * 1.005), bd(c * 0.995), bd(c), 1000L));
        }
        return out;
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    /** Steady climb of `dailyPct` with a small zig-zag so RSI stays below 100. */
    private static double[] trend(int n, double dailyPct, double wiggle) {
        double[] c = new double[n];
        double p = 100;
        for (int i = 0; i < n; i++) {
            p *= 1 + dailyPct / 100 + (i % 2 == 0 ? wiggle : -wiggle) / 100;
            c[i] = p;
        }
        return c;
    }

    @Test
    void tooLittleHistoryGivesNoAnalysis() {
        assertThat(StockAnalysis.of(bars(trend(100, 0.1, 0.5)))).isNull();
    }

    @Test
    void measuresTrendAndRisk() {
        StockAnalysis a = StockAnalysis.of(bars(trend(500, 0.1, 0.6)));

        assertThat(a).isNotNull();
        assertThat(a.price()).isGreaterThan(a.sma20());
        assertThat(a.sma50()).isGreaterThan(a.sma200());
        assertThat(a.return6m()).isCloseTo((Math.pow(1.001, 126) - 1) * 100, within(1.0));
        assertThat(a.rsi14()).isBetween(50.0, 70.0);
        assertThat(a.maxDrawdown6m()).isLessThan(1.0);
        // 0.1%/day compounds to ~2.1% over 21 days, so a 5% month never happens.
        assertThat(a.hitRateMonth()).isZero();
    }

    @Test
    void hitRateCountsWindowsThatReachedTheGain() {
        double[] up = new double[60];
        for (int i = 0; i < up.length; i++) up[i] = 100 + i; // +5 over 5 days, always >= 3%
        assertThat(StockAnalysis.hitRate(up, 5, 0.03)).isEqualTo(100.0);
        double[] flat = new double[60];
        Arrays.fill(flat, 100);
        assertThat(StockAnalysis.hitRate(flat, 5, 0.03)).isZero();
    }

    @Test
    void monthlyRanksOnlyPassingStocksAndPrefersSteadierOnes() {
        StockAnalysis steady = StockAnalysis.of(bars(trend(500, 0.15, 0.4)));
        StockAnalysis choppy = StockAnalysis.of(bars(trend(500, 0.15, 1.6)));
        StockAnalysis falling = StockAnalysis.of(bars(trend(500, -0.1, 0.5)));

        List<ScreenerService.Pick> picks = ScreenerService.rank(IndexUniverse.NIFTY50, Horizon.MONTHLY,
                Map.of("NSE:STEADY", steady, "NSE:CHOPPY", choppy, "NSE:FALLING", falling),
                Map.of("NSE:STEADY", new ConstituentService.Constituent("STEADY", "Steady Ltd.", "Capital Goods")), 10);

        assertThat(picks).extracting(ScreenerService.Pick::symbol).containsExactly("STEADY", "CHOPPY");
        ScreenerService.Pick top = picks.get(0);
        assertThat(top.name()).isEqualTo("Steady Ltd.");
        assertThat(top.industry()).isEqualTo("Capital Goods");
        assertThat(picks.get(1).name()).isEqualTo("CHOPPY"); // no constituent info: falls back to the symbol
        assertTwoToOne(top);
        assertThat(top.setup()).isNotNull();
        assertThat(top.reasons().get(0)).isNotBlank();
    }

    @Test
    void midcapsAllowMoreVolatility() {
        // A big daily zig-zag puts volatility between 35% and 45% a year: over the Nifty 50 limit, under the midcap one.
        StockAnalysis jumpy = StockAnalysis.of(bars(trend(500, 0.2, 2.6)));
        assertThat(jumpy.volatility()).isBetween(35.0, 45.0);
        Map<String, StockAnalysis> one = Map.of("NSE:JUMPY", jumpy);

        assertThat(ScreenerService.rank(IndexUniverse.NIFTY50, Horizon.MONTHLY, one, Map.of(), 10)).isEmpty();
        assertThat(ScreenerService.rank(IndexUniverse.MIDCAP_SELECT, Horizon.MONTHLY, one, Map.of(), 10)).hasSize(1);
    }

    @Test
    void parsesNiftyIndicesCsv() {
        String csv = "\uFEFFCompany Name,Industry,Symbol,Series,ISIN Code\n"
                + "AU Small Finance Bank Ltd.,Financial Services,AUBANK,EQ,INE949L01017\n"
                + "\"Info Edge (India) Ltd.\",Consumer Services,NAUKRI,EQ,INE663F01032\n";
        assertThat(ConstituentService.parse(csv)).containsExactly(
                new ConstituentService.Constituent("AUBANK", "AU Small Finance Bank Ltd.", "Financial Services"),
                new ConstituentService.Constituent("NAUKRI", "Info Edge (India) Ltd.", "Consumer Services"));
    }

    @Test
    void weeklyPlanIsTwoToOneWithAStopBelowTheBuyZone() {
        StockAnalysis steady = StockAnalysis.of(bars(trend(500, 0.15, 0.4)));
        ScreenerService.Pick p = ScreenerService.toPick(Horizon.WEEKLY, 1, "NSE:STEADY", null, steady);

        assertTwoToOne(p);
        assertThat(p.stopLoss()).isLessThan(p.buyLow());
        assertThat(p.buyLow()).isLessThan(p.buyHigh());
        assertThat(p.hitRate()).isEqualTo(Math.round(steady.hitRateWeek() * 100) / 100.0);
    }

    @Test
    void measuresSwingLevelsAndVolume() {
        double[] c = trend(300, 0.1, 0.4);
        List<Candle> b = bars(c);
        // Triple the volume on the last bar.
        Candle last = b.get(b.size() - 1);
        b.set(b.size() - 1, new Candle(last.time(), last.open(), last.high(), last.low(), last.close(), 3000L));
        StockAnalysis a = StockAnalysis.of(b);

        assertThat(a.volumeRatio()).isCloseTo(3.0, within(1e-9));
        assertThat(a.swingLow10()).isCloseTo(StockAnalysis.min(lows(c), 290, 300), within(1e-9));
        assertThat(a.high20()).isCloseTo(StockAnalysis.max(highs(c), 279, 299), within(1e-9));
        assertThat(a.swingLow20()).isLessThanOrEqualTo(a.swingLow10());
    }

    private static double[] lows(double[] c) {
        double[] l = new double[c.length];
        for (int i = 0; i < c.length; i++) l[i] = bd(c[i] * 0.995).doubleValue();
        return l;
    }

    private static double[] highs(double[] c) {
        double[] h = new double[c.length];
        for (int i = 0; i < c.length; i++) h[i] = bd(c[i] * 1.005).doubleValue();
        return h;
    }

    /** Target sits twice the risk above the middle of the buy zone (allowing for rounding to paise). */
    private static void assertTwoToOne(ScreenerService.Pick p) {
        double entry = (p.buyLow() + p.buyHigh()) / 2;
        assertThat(p.target() - entry).isCloseTo(2 * (entry - p.stopLoss()), within(0.05));
    }
}
