package com.stocktracker.marketdata;

import java.math.BigDecimal;
import java.time.Instant;

/** A point-in-time price snapshot for one instrument. Fields a provider can't fill stay null. */
public record Quote(
        String key,
        Exchange exchange,
        String symbol,
        BigDecimal lastPrice,
        BigDecimal change,
        BigDecimal changePercent,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal previousClose,
        Long volume,
        BigDecimal week52High,
        BigDecimal week52Low,
        Instant timestamp,
        String source
) {
}
