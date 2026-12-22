package com.stocktracker.live;

import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Quote;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class QuoteController {

    private final QuoteCache cache;
    private final MarketDataProvider provider;

    public QuoteController(QuoteCache cache, MarketDataProvider provider) {
        this.cache = cache;
        this.provider = provider;
    }

    @GetMapping("/quotes")
    public List<Quote> quotes() {
        return cache.all();
    }

    /** Lets the UI show which provider is live and whether the market is open. */
    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("provider", provider.name(), "marketOpen", MarketHours.isOpen(ZonedDateTime.now()));
    }
}
