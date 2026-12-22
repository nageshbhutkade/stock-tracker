package com.stocktracker.marketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code marketdata.*}.
 *
 * @param provider     which provider to use: "mock" (default when unset), "yahoo" or "groww"
 * @param pollInterval how often to refresh quotes, in milliseconds
 * @param marketHoursOnly when true, real providers are only polled 09:00-15:45 IST on weekdays
 * @param groww        Groww Trade API credentials
 * @param yahoo        Yahoo Finance settings
 */
@ConfigurationProperties(prefix = "marketdata")
public record MarketDataProperties(
        String provider,
        Long pollInterval,
        Boolean marketHoursOnly,
        Groww groww,
        Yahoo yahoo
) {
    public MarketDataProperties {
        if (provider == null || provider.isBlank()) provider = "mock";
        if (pollInterval == null) pollInterval = 5000L;
        if (marketHoursOnly == null) marketHoursOnly = true;
        if (groww == null) groww = new Groww(null, null, null, null, null);
        if (yahoo == null) yahoo = new Yahoo(null, null);
    }

    /**
     * Either set {@code accessToken} directly (daily token from Groww's API settings page),
     * or set {@code apiKey} + {@code apiSecret} (the key must be approved for the day on
     * Groww's API keys page) and the app creates the token itself.
     */
    public record Groww(String baseUrl, String accessToken, String apiKey, String apiSecret, Integer maxRequestsPerSecond) {
        public Groww {
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://api.groww.in";
            if (maxRequestsPerSecond == null) maxRequestsPerSecond = 8;
        }
    }

    /** Free Yahoo Finance chart endpoint. Keep requests modest: Yahoo rate-limits heavy use. */
    public record Yahoo(String baseUrl, Integer maxRequestsPerSecond) {
        public Yahoo {
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://query1.finance.yahoo.com";
            if (maxRequestsPerSecond == null) maxRequestsPerSecond = 5;
        }
    }
}
