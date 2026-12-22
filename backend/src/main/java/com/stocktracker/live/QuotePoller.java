package com.stocktracker.live;

import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProperties;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Quote;
import com.stocktracker.watchlist.WatchlistItem;
import com.stocktracker.watchlist.WatchlistRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.List;

/**
 * Every {@code marketdata.poll-interval} ms: fetch quotes for the watchlist from the
 * active provider, cache them, and push them to browsers on /topic/quotes.
 */
@Component
public class QuotePoller {

    public static final String QUOTES_TOPIC = "/topic/quotes";
    private static final Logger log = LoggerFactory.getLogger(QuotePoller.class);

    private final MarketDataProvider provider;
    private final WatchlistRepository watchlist;
    private final QuoteCache cache;
    private final SimpMessagingTemplate messaging;
    private final MarketDataProperties props;

    public QuotePoller(MarketDataProvider provider, WatchlistRepository watchlist, QuoteCache cache,
                       SimpMessagingTemplate messaging, MarketDataProperties props) {
        this.provider = provider;
        this.watchlist = watchlist;
        this.cache = cache;
        this.messaging = messaging;
        this.props = props;
        log.info("Market data provider: {}", provider.name());
    }

    @Scheduled(fixedDelayString = "${marketdata.poll-interval:5000}", initialDelay = 1000)
    public void poll() {
        boolean isMock = "mock".equals(provider.name());
        boolean closed = !isMock && props.marketHoursOnly() && !MarketHours.isOpen(ZonedDateTime.now());
        List<Instrument> instruments = watchlist.findAll().stream().map(WatchlistItem::toInstrument)
                // Market closed: prices don't move, so only fetch stocks we have no price for yet
                // (after a restart or a new add), to show the last close.
                .filter(i -> !closed || cache.get(i.key()).isEmpty())
                .toList();
        if (instruments.isEmpty()) return;
        try {
            List<Quote> quotes = provider.fetchQuotes(instruments);
            cache.putAll(quotes);
            if (!quotes.isEmpty()) messaging.convertAndSend(QUOTES_TOPIC, quotes);
        } catch (RuntimeException e) {
            log.warn("Quote poll failed: {}", e.getMessage());
        }
    }
}
