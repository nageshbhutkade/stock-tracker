package com.stocktracker.screener;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code screener.*}. Which stocks are scanned comes from {@link IndexUniverse}.
 *
 * @param refreshInterval ms between full re-scans
 * @param picks           how many stocks to return per index and horizon, at most
 * @param parallelism     history downloads in flight at once
 */
@ConfigurationProperties(prefix = "screener")
public record ScreenerProperties(Long refreshInterval, Integer picks, Integer parallelism) {

    public ScreenerProperties {
        if (refreshInterval == null) refreshInterval = 30 * 60_000L;
        if (picks == null) picks = 10;
        if (parallelism == null) parallelism = 4;
    }
}
