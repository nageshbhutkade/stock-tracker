package com.stocktracker.live;

import com.stocktracker.marketdata.Quote;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Latest quote per instrument key, kept in memory. */
@Component
public class QuoteCache {

    private final Map<String, Quote> latest = new ConcurrentHashMap<>();

    public void putAll(Collection<Quote> quotes) {
        quotes.forEach(q -> latest.put(q.key(), q));
    }

    public Optional<Quote> get(String key) {
        return Optional.ofNullable(latest.get(key));
    }

    public void remove(String key) {
        latest.remove(key);
    }

    public List<Quote> all() {
        return List.copyOf(latest.values());
    }
}
