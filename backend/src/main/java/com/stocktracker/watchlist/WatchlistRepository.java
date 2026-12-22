package com.stocktracker.watchlist;

import com.stocktracker.marketdata.Exchange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WatchlistRepository extends JpaRepository<WatchlistItem, Long> {
    boolean existsByExchangeAndSymbol(Exchange exchange, String symbol);
    List<WatchlistItem> findAllByOrderByAddedAtAsc();
}
