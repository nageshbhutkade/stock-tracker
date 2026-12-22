package com.stocktracker.marketdata;

import java.math.BigDecimal;

/**
 * One OHLCV bar.
 *
 * @param time bar start, in epoch seconds (UTC)
 */
public record Candle(long time, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close, Long volume) {
}
