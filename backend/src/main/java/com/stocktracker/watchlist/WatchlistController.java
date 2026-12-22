package com.stocktracker.watchlist;

import com.stocktracker.live.QuoteCache;
import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import com.stocktracker.marketdata.MarketDataProvider;
import com.stocktracker.marketdata.Quote;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/watchlist")
public class WatchlistController {

    public record AddRequest(
            @NotNull Exchange exchange,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9&_\\-]{1,40}") String symbol) {
    }

    /** One row of the watchlist: the item plus its latest quote, if any yet. */
    public record WatchlistEntry(Long id, Exchange exchange, String symbol, String key, Instant addedAt, Quote quote) {
    }

    private final WatchlistRepository repository;
    private final QuoteCache quotes;
    private final MarketDataProvider provider;

    public WatchlistController(WatchlistRepository repository, QuoteCache quotes, MarketDataProvider provider) {
        this.repository = repository;
        this.quotes = quotes;
        this.provider = provider;
    }

    @GetMapping
    public List<WatchlistEntry> list() {
        return repository.findAllByOrderByAddedAtAsc().stream().map(this::toEntry).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WatchlistEntry add(@Valid @RequestBody AddRequest request) {
        Instrument instrument = new Instrument(request.exchange(), request.symbol());
        if (repository.existsByExchangeAndSymbol(instrument.exchange(), instrument.symbol())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, instrument.key() + " is already on the watchlist");
        }
        // Check the symbol exists before saving it, and show its price straight away.
        List<Quote> found = provider.fetchQuotes(List.of(instrument));
        if (found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, instrument.key() + " was not found");
        }
        quotes.putAll(found);
        return toEntry(repository.save(new WatchlistItem(instrument)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long id) {
        WatchlistItem item = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        repository.delete(item);
        quotes.remove(item.toInstrument().key());
    }

    private WatchlistEntry toEntry(WatchlistItem item) {
        String key = item.toInstrument().key();
        return new WatchlistEntry(item.getId(), item.getExchange(), item.getSymbol(), key, item.getAddedAt(),
                quotes.get(key).orElse(null));
    }
}
