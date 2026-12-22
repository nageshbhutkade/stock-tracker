package com.stocktracker.live;

import com.stocktracker.marketdata.Candle;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Timeframe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Historical bars for the chart and its indicators, e.g.
 * {@code GET /api/history?key=NSE:RELIANCE&timeframe=M6}. Responses are cached briefly
 * so switching stocks or timeframes doesn't hammer the provider.
 */
@RestController
@RequestMapping("/api")
public class HistoryController {

    private static final Logger log = LoggerFactory.getLogger(HistoryController.class);
    private static final long INTRADAY_TTL_MS = 30_000;
    private static final long DAILY_TTL_MS = 5 * 60_000;
    private static final int MAX_CACHED = 200;

    private record Cached(List<Candle> candles, long expiresAt) {
    }

    private final MarketDataProvider provider;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public HistoryController(MarketDataProvider provider) {
        this.provider = provider;
    }

    @GetMapping("/history")
    public List<Candle> history(@RequestParam String key, @RequestParam(defaultValue = "M6") Timeframe timeframe) {
        Instrument instrument = parseKey(key);
        String cacheKey = instrument.key() + "|" + timeframe;
        long now = System.currentTimeMillis();
        Cached hit = cache.get(cacheKey);
        if (hit != null && hit.expiresAt() > now) return hit.candles();
        try {
            List<Candle> candles = provider.history(instrument, timeframe);
            if (cache.size() >= MAX_CACHED) cache.clear();
            cache.put(cacheKey, new Cached(candles, now + (timeframe.intraday() ? INTRADAY_TTL_MS : DAILY_TTL_MS)));
            return candles;
        } catch (RestClientException e) {
            log.warn("History failed for {} {}: {}", instrument.key(), timeframe, e.getMessage());
            if (hit != null) return hit.candles();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Market data source unavailable");
        }
    }

    private static Instrument parseKey(String key) {
        int colon = key.indexOf(':');
        try {
            if (colon < 1) throw new IllegalArgumentException("expected EXCHANGE:SYMBOL");
            Exchange exchange = Exchange.valueOf(key.substring(0, colon).toUpperCase(Locale.ROOT));
            String symbol = key.substring(colon + 1);
            if (!symbol.matches("[A-Za-z0-9&_\\-]{1,40}")) throw new IllegalArgumentException("bad symbol");
            return new Instrument(exchange, symbol);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bad key: " + key);
        }
    }
}
