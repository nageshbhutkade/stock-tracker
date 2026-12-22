package com.stocktracker.marketdata;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MockMarketDataProviderTest {

    @Test
    void returnsAQuotePerInstrumentWithConsistentFields() {
        var provider = new MockMarketDataProvider();
        var instruments = List.of(new Instrument(Exchange.NSE, "TCS"), new Instrument(Exchange.BSE, "TCS"));

        provider.fetchQuotes(instruments);
        List<Quote> quotes = provider.fetchQuotes(instruments);

        assertThat(quotes).hasSize(2);
        for (Quote q : quotes) {
            assertThat(q.lastPrice()).isPositive();
            assertThat(q.high()).isGreaterThanOrEqualTo(q.lastPrice());
            assertThat(q.low()).isLessThanOrEqualTo(q.lastPrice());
            assertThat(q.change()).isEqualByComparingTo(q.lastPrice().subtract(q.previousClose()));
        }
    }
}
