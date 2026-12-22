package com.stocktracker.marketdata;

import java.util.Collection;
import java.util.List;

/**
 * The one seam between the app and a market-data source.
 * Add a new broker (Upstox, FYERS, Kite...) by implementing this interface and
 * registering it as a bean when {@code marketdata.provider} has its name.
 */
public interface MarketDataProvider {

    /** Short name shown in the UI, e.g. "mock", "yahoo" or "groww". */
    String name();

    /**
     * Fetch the latest quotes. Implementations should skip instruments they could not
     * fetch rather than fail the whole batch.
     */
    List<Quote> fetchQuotes(Collection<Instrument> instruments);

    /**
     * Historical bars for charts and indicators, oldest first. Providers without history
     * return an empty list and the UI falls back to live ticks only.
     */
    default List<Candle> history(Instrument instrument, Timeframe timeframe) {
        return List.of();
    }

    /** Company name, e.g. "Larsen & Toubro Limited", used to search news. Null if unknown. */
    default String companyName(Instrument instrument) {
        return null;
    }
}
