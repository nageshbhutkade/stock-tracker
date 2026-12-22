package com.stocktracker.marketdata;

import java.util.Locale;

/** A tradable stock on one exchange, e.g. NSE:RELIANCE or BSE:RELIANCE. */
public record Instrument(Exchange exchange, String symbol) {

    public Instrument {
        if (exchange == null) throw new IllegalArgumentException("exchange is required");
        if (symbol == null || symbol.isBlank()) throw new IllegalArgumentException("symbol is required");
        symbol = symbol.trim().toUpperCase(Locale.ROOT);
    }

    /** Key used in the API and on the WebSocket, e.g. "NSE:RELIANCE". */
    public String key() {
        return exchange + ":" + symbol;
    }
}
