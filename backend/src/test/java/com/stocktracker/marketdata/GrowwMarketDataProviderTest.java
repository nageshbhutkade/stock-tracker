package com.stocktracker.marketdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class GrowwMarketDataProviderTest {

    @Test
    void mapsGrowwQuotePayload() throws Exception {
        JsonNode payload = new ObjectMapper().readTree("""
                {"last_price": 2950.5, "day_change": 12.3, "day_change_perc": 0.42,
                 "ohlc": {"open": 2940, "high": 2960, "low": 2930, "close": 2938.2},
                 "volume": 1234567, "week_52_high": 3200, "week_52_low": 2200,
                 "last_trade_time": 1766390400000}
                """);
        Quote q = GrowwMarketDataProvider.toQuote(new Instrument(Exchange.NSE, "reliance"), payload, Instant.EPOCH);

        assertThat(q.key()).isEqualTo("NSE:RELIANCE");
        assertThat(q.lastPrice()).isEqualByComparingTo("2950.5");
        assertThat(q.changePercent()).isEqualByComparingTo("0.42");
        assertThat(q.previousClose()).isEqualByComparingTo("2938.2");
        assertThat(q.volume()).isEqualTo(1234567L);
        assertThat(q.timestamp()).isEqualTo(Instant.ofEpochMilli(1766390400000L));
        assertThat(q.source()).isEqualTo("groww");
    }

    @Test
    void missingFieldsBecomeNull() throws Exception {
        JsonNode payload = new ObjectMapper().readTree("{\"last_price\": 10}");
        Quote q = GrowwMarketDataProvider.toQuote(new Instrument(Exchange.BSE, "ITC"), payload, Instant.EPOCH);
        assertThat(q.lastPrice()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(q.open()).isNull();
        assertThat(q.volume()).isNull();
        assertThat(q.timestamp()).isEqualTo(Instant.EPOCH);
    }

    @Test
    void checksumIsSha256OfSecretPlusTimestamp() {
        // sha256("abc") is a well-known test vector
        assertThat(GrowwTokenService.checksum("a", "bc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
