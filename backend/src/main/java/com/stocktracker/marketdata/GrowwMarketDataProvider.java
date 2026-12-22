package com.stocktracker.marketdata;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Groww Trade API (paid subscription, about Rs 499/month + GST as of late 2026).
 * Polls GET /v1/live-data/quote once per instrument, throttled under Groww's
 * live-data limit of 10 requests/second and 300/minute.
 *
 * <p>Keep the watchlist small (about 20 symbols at a 5-second interval stays under
 * 300 requests/minute) or raise {@code marketdata.poll-interval}.
 */
public class GrowwMarketDataProvider implements MarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(GrowwMarketDataProvider.class);

    private final RestClient http;
    private final GrowwTokenService tokens;
    private final long minGapMillis;

    public GrowwMarketDataProvider(RestClient http, GrowwTokenService tokens, int maxRequestsPerSecond) {
        this.http = http;
        this.tokens = tokens;
        this.minGapMillis = 1000L / Math.max(1, maxRequestsPerSecond);
    }

    @Override
    public String name() {
        return "groww";
    }

    @Override
    public List<Quote> fetchQuotes(Collection<Instrument> instruments) {
        List<Quote> quotes = new ArrayList<>(instruments.size());
        for (Instrument instrument : instruments) {
            try {
                JsonNode payload = fetchQuote(instrument, true);
                if (payload != null) quotes.add(toQuote(instrument, payload, Instant.now()));
            } catch (RestClientException e) {
                log.warn("Groww quote failed for {}: {}", instrument.key(), e.getMessage());
            }
            sleepQuietly(minGapMillis);
        }
        return quotes;
    }

    private JsonNode fetchQuote(Instrument instrument, boolean retryOnUnauthorized) {
        try {
            JsonNode body = http.get()
                    .uri(b -> b.path("/v1/live-data/quote")
                            .queryParam("exchange", instrument.exchange().name())
                            .queryParam("segment", "CASH")
                            .queryParam("trading_symbol", instrument.symbol())
                            .build())
                    .header("Authorization", "Bearer " + tokens.token())
                    .header("Accept", "application/json")
                    .header("X-API-VERSION", "1.0")
                    .retrieve()
                    .body(JsonNode.class);
            return body == null ? null : body.get("payload");
        } catch (HttpClientErrorException.Unauthorized e) {
            tokens.invalidate();
            if (retryOnUnauthorized) return fetchQuote(instrument, false);
            throw e;
        }
    }

    /** Maps Groww's quote payload to our Quote. Package-private for tests. */
    static Quote toQuote(Instrument instrument, JsonNode p, Instant now) {
        JsonNode ohlc = p.path("ohlc");
        Instant ts = p.hasNonNull("last_trade_time")
                ? Instant.ofEpochMilli(p.get("last_trade_time").asLong())
                : now;
        return new Quote(instrument.key(), instrument.exchange(), instrument.symbol(),
                dec(p, "last_price"), dec(p, "day_change"), dec(p, "day_change_perc"),
                dec(ohlc, "open"), dec(ohlc, "high"), dec(ohlc, "low"), dec(ohlc, "close"),
                p.hasNonNull("volume") ? p.get("volume").asLong() : null,
                dec(p, "week_52_high"), dec(p, "week_52_low"),
                ts, "groww");
    }

    private static BigDecimal dec(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.decimalValue();
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
