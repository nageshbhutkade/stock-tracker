package com.stocktracker.marketdata;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Free prices from Yahoo Finance's public chart endpoint ({@code /v8/finance/chart}).
 * NSE symbols map to {@code SYMBOL.NS}, BSE to {@code SYMBOL.BO}.
 *
 * <p>No account or key is needed, but the endpoint is unofficial: Yahoo can change it or
 * rate-limit it without notice, and Indian prices can lag the exchange by a few minutes.
 * For personal tracking only.
 */
public class YahooMarketDataProvider implements MarketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(YahooMarketDataProvider.class);

    private final RestClient http;
    private final long minGapMillis;
    private final java.util.Map<String, String> names = new java.util.concurrent.ConcurrentHashMap<>();

    public YahooMarketDataProvider(RestClient http, int maxRequestsPerSecond) {
        this.http = http;
        this.minGapMillis = 1000L / Math.max(1, maxRequestsPerSecond);
    }

    @Override
    public String name() {
        return "yahoo";
    }

    @Override
    public List<Quote> fetchQuotes(Collection<Instrument> instruments) {
        List<Quote> quotes = new ArrayList<>(instruments.size());
        for (Instrument instrument : instruments) {
            try {
                JsonNode result = chart(instrument, "1d", "1d");
                if (result != null) quotes.add(toQuote(instrument, result, Instant.now()));
            } catch (HttpClientErrorException.NotFound e) {
                log.warn("Yahoo has no data for {} ({})", instrument.key(), yahooSymbol(instrument));
            } catch (RestClientException e) {
                log.warn("Yahoo quote failed for {}: {}", instrument.key(), e.getMessage());
            }
            sleepQuietly(minGapMillis);
        }
        return quotes;
    }

    @Override
    public List<Candle> history(Instrument instrument, Timeframe timeframe) {
        try {
            JsonNode result = chart(instrument, timeframe.range(), timeframe.interval());
            return result == null ? List.of() : toCandles(result);
        } catch (HttpClientErrorException.NotFound e) {
            return List.of();
        }
    }

    @Override
    public String companyName(Instrument instrument) {
        return names.computeIfAbsent(instrument.key(), k -> {
            try {
                JsonNode result = chart(instrument, "1d", "1d");
                JsonNode meta = result == null ? null : result.path("meta");
                if (meta == null) return null;
                String name = meta.path("longName").asText("");
                return name.isBlank() ? meta.path("shortName").asText(null) : name;
            } catch (RestClientException e) {
                return null;
            }
        });
    }

    private JsonNode chart(Instrument instrument, String range, String interval) {
        JsonNode body = http.get()
                .uri(b -> b.path("/v8/finance/chart/{symbol}")
                        .queryParam("range", range)
                        .queryParam("interval", interval)
                        .build(yahooSymbol(instrument)))
                .retrieve()
                .body(JsonNode.class);
        JsonNode result = body == null ? null : body.path("chart").path("result").path(0);
        return result == null || result.isMissingNode() || result.isNull() ? null : result;
    }

    static String yahooSymbol(Instrument instrument) {
        return instrument.symbol() + (instrument.exchange() == Exchange.BSE ? ".BO" : ".NS");
    }

    /** Maps a chart result (range=1d) to our Quote. Package-private for tests. */
    static Quote toQuote(Instrument instrument, JsonNode result, Instant now) {
        JsonNode meta = result.path("meta");
        BigDecimal last = dec(meta, "regularMarketPrice");
        BigDecimal prevClose = dec(meta, "previousClose");
        if (prevClose == null) prevClose = dec(meta, "chartPreviousClose");
        BigDecimal change = null;
        BigDecimal pct = null;
        if (last != null && prevClose != null && prevClose.signum() != 0) {
            change = last.subtract(prevClose).setScale(2, RoundingMode.HALF_UP);
            pct = change.multiply(BigDecimal.valueOf(100)).divide(prevClose, 2, RoundingMode.HALF_UP);
        }
        BigDecimal open = firstValue(result.path("indicators").path("quote").path(0).path("open"));
        Instant ts = meta.hasNonNull("regularMarketTime")
                ? Instant.ofEpochSecond(meta.get("regularMarketTime").asLong())
                : now;
        return new Quote(instrument.key(), instrument.exchange(), instrument.symbol(),
                last, change, pct, open,
                dec(meta, "regularMarketDayHigh"), dec(meta, "regularMarketDayLow"), prevClose,
                meta.hasNonNull("regularMarketVolume") ? meta.get("regularMarketVolume").asLong() : null,
                dec(meta, "fiftyTwoWeekHigh"), dec(meta, "fiftyTwoWeekLow"),
                ts, "yahoo");
    }

    /** Maps a chart result to bars, skipping bars Yahoo left empty. Package-private for tests. */
    static List<Candle> toCandles(JsonNode result) {
        JsonNode times = result.path("timestamp");
        JsonNode q = result.path("indicators").path("quote").path(0);
        List<Candle> candles = new ArrayList<>(times.size());
        for (int i = 0; i < times.size(); i++) {
            BigDecimal close = at(q.path("close"), i);
            if (close == null) continue;
            BigDecimal open = orElse(at(q.path("open"), i), close);
            BigDecimal high = orElse(at(q.path("high"), i), close.max(open));
            BigDecimal low = orElse(at(q.path("low"), i), close.min(open));
            JsonNode vol = q.path("volume").path(i);
            candles.add(new Candle(times.get(i).asLong(), open, high, low, close,
                    vol.isNumber() ? vol.asLong() : null));
        }
        return candles;
    }

    private static BigDecimal firstValue(JsonNode array) {
        for (JsonNode v : array) {
            if (v.isNumber()) return round(v.decimalValue());
        }
        return null;
    }

    private static BigDecimal at(JsonNode array, int i) {
        JsonNode v = array.path(i);
        return v.isNumber() ? round(v.decimalValue()) : null;
    }

    private static BigDecimal dec(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || !v.isNumber() ? null : round(v.decimalValue());
    }

    private static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal orElse(BigDecimal v, BigDecimal fallback) {
        return v != null ? v : fallback;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
