package com.stocktracker.marketdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class YahooMarketDataProviderTest {

    /** Trimmed from a real /v8/finance/chart/TCS.NS?range=1d&interval=1d response. */
    private static final String DAILY = """
            {"meta": {"regularMarketPrice": 2533.0, "chartPreviousClose": 2513.7,
                      "regularMarketDayHigh": 2552.8, "regularMarketDayLow": 2489.6,
                      "regularMarketVolume": 1953017, "fiftyTwoWeekHigh": 3200.1, "fiftyTwoWeekLow": 2100.5,
                      "regularMarketTime": 1797934166},
             "timestamp": [1797934166],
             "indicators": {"quote": [{"open": [2516.0], "high": [2552.800048828125], "low": [2489.60009765625],
                                       "close": [2533.0], "volume": [1953017]}]}}
            """;

    @Test
    void mapsSymbolsToYahooSuffixes() {
        assertThat(YahooMarketDataProvider.yahooSymbol(new Instrument(Exchange.NSE, "tcs"))).isEqualTo("TCS.NS");
        assertThat(YahooMarketDataProvider.yahooSymbol(new Instrument(Exchange.BSE, "TCS"))).isEqualTo("TCS.BO");
    }

    @Test
    void mapsChartMetaToQuote() throws Exception {
        JsonNode result = new ObjectMapper().readTree(DAILY);
        Quote q = YahooMarketDataProvider.toQuote(new Instrument(Exchange.NSE, "TCS"), result, Instant.EPOCH);

        assertThat(q.key()).isEqualTo("NSE:TCS");
        assertThat(q.lastPrice()).isEqualByComparingTo("2533.00");
        assertThat(q.previousClose()).isEqualByComparingTo("2513.70");
        assertThat(q.change()).isEqualByComparingTo("19.30");
        assertThat(q.changePercent()).isEqualByComparingTo("0.77");
        assertThat(q.open()).isEqualByComparingTo("2516.00");
        assertThat(q.volume()).isEqualTo(1953017L);
        assertThat(q.timestamp()).isEqualTo(Instant.ofEpochSecond(1797934166L));
        assertThat(q.source()).isEqualTo("yahoo");
    }

    @Test
    void skipsEmptyBarsAndRoundsPrices() throws Exception {
        JsonNode result = new ObjectMapper().readTree("""
                {"timestamp": [100, 200, 300],
                 "indicators": {"quote": [{"open": [10.004, null, 11], "high": [10.5, null, 11.2],
                                           "low": [9.9, null, 10.8], "close": [10.2, null, 11.1],
                                           "volume": [500, null, 700]}]}}
                """);
        List<Candle> candles = YahooMarketDataProvider.toCandles(result);

        assertThat(candles).extracting(Candle::time).containsExactly(100L, 300L);
        assertThat(candles.get(0).open()).isEqualByComparingTo("10.00");
        assertThat(candles.get(1).volume()).isEqualTo(700L);
    }
}
