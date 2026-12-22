package com.stocktracker.watchlist;

import com.stocktracker.marketdata.Exchange;
import com.stocktracker.marketdata.Instrument;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(name = "watchlist_item", uniqueConstraints = @UniqueConstraint(columnNames = {"exchange", "symbol"}))
public class WatchlistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Exchange exchange;

    @Column(nullable = false, length = 40)
    private String symbol;

    @Column(nullable = false)
    private Instant addedAt;

    protected WatchlistItem() {
    }

    public WatchlistItem(Instrument instrument) {
        this.exchange = instrument.exchange();
        this.symbol = instrument.symbol();
        this.addedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Exchange getExchange() { return exchange; }
    public String getSymbol() { return symbol; }
    public Instant getAddedAt() { return addedAt; }

    public Instrument toInstrument() {
        return new Instrument(exchange, symbol);
    }
}
