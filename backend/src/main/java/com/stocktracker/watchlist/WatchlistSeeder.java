package com.stocktracker.watchlist;

import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/** Adds a few well-known stocks the first time the app starts, so the screen isn't empty. */
@Component
public class WatchlistSeeder implements ApplicationRunner {

    private final WatchlistRepository repository;

    public WatchlistSeeder(WatchlistRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) return;
        List.of(new Instrument(Exchange.NSE, "RELIANCE"),
                        new Instrument(Exchange.NSE, "TCS"),
                        new Instrument(Exchange.NSE, "HDFCBANK"),
                        new Instrument(Exchange.NSE, "INFY"),
                        new Instrument(Exchange.BSE, "ITC"))
                .forEach(i -> repository.save(new WatchlistItem(i)));
    }
}
