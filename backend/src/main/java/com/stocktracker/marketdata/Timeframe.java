package com.stocktracker.marketdata;

/**
 * Chart timeframes offered by the UI: how far back to look and the bar size.
 * {@code range} and {@code interval} use Yahoo's names; other providers map them as needed.
 */
public enum Timeframe {
    D1("1d", "5m", 300),
    D5("5d", "15m", 900),
    M1("1mo", "60m", 3600),
    M6("6mo", "1d", 86_400),
    Y1("1y", "1d", 86_400),
    Y2("2y", "1d", 86_400),
    Y5("5y", "1wk", 604_800),
    /** Five years of daily bars: what the setup backtest replays. */
    Y5_DAILY("5y", "1d", 86_400);

    private final String range;
    private final String interval;
    private final long barSeconds;

    Timeframe(String range, String interval, long barSeconds) {
        this.range = range;
        this.interval = interval;
        this.barSeconds = barSeconds;
    }

    public String range() {
        return range;
    }

    public String interval() {
        return interval;
    }

    /** Length of one bar in seconds. */
    public long barSeconds() {
        return barSeconds;
    }

    public boolean intraday() {
        return barSeconds < 86_400;
    }
}
