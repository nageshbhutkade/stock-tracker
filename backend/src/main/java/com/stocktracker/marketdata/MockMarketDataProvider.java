package com.stocktracker.marketdata;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Free, offline provider that random-walks prices. Use it to build the UI without any
 * broker account. Default when {@code marketdata.provider} is unset.
 */
@Component
@ConditionalOnProperty(name = "marketdata.provider", havingValue = "mock", matchIfMissing = true)
public class MockMarketDataProvider implements MarketDataProvider {

    private record State(BigDecimal prevClose, BigDecimal open, BigDecimal high, BigDecimal low,
                         BigDecimal last, long volume) {
    }

    private final Map<String, State> states = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public List<Quote> fetchQuotes(Collection<Instrument> instruments) {
        List<Quote> quotes = new ArrayList<>(instruments.size());
        for (Instrument instrument : instruments) {
            State s = states.compute(instrument.key(), (k, prev) -> prev == null ? seed(k) : step(prev));
            BigDecimal change = s.last().subtract(s.prevClose());
            BigDecimal pct = change.multiply(BigDecimal.valueOf(100)).divide(s.prevClose(), 2, RoundingMode.HALF_UP);
            quotes.add(new Quote(instrument.key(), instrument.exchange(), instrument.symbol(),
                    s.last(), change, pct, s.open(), s.high(), s.low(), s.prevClose(), s.volume(),
                    s.prevClose().multiply(BigDecimal.valueOf(1.25)).setScale(2, RoundingMode.HALF_UP),
                    s.prevClose().multiply(BigDecimal.valueOf(0.75)).setScale(2, RoundingMode.HALF_UP),
                    Instant.now(), name()));
        }
        return quotes;
    }

    /** Random-walk bars ending at the current mock price, so charts and indicators work offline. */
    @Override
    public List<Candle> history(Instrument instrument, Timeframe timeframe) {
        State s = states.computeIfAbsent(instrument.key(), this::seed);
        int bars = switch (timeframe) {
            case Y5_DAILY -> 1250;
            case Y2 -> 500;
            default -> 150;
        };
        long step = timeframe.barSeconds();
        long end = Instant.now().getEpochSecond() / step * step;
        java.util.Random r = new java.util.Random(instrument.key().hashCode() * 31L + timeframe.ordinal());
        double price = s.last().doubleValue();
        List<Candle> out = new ArrayList<>(bars);
        // Walk backwards from the live price, then reverse so bars are oldest first.
        for (int i = 0; i < bars; i++) {
            double close = price;
            double open = close / (1 + r.nextGaussian() * 0.01);
            double high = Math.max(open, close) * (1 + Math.abs(r.nextGaussian()) * 0.004);
            double low = Math.min(open, close) * (1 - Math.abs(r.nextGaussian()) * 0.004);
            out.add(new Candle(end - i * step, bd(open), bd(high), bd(low), bd(close), 10_000L + r.nextInt(90_000)));
            price = open;
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }

    /** Same symbol always starts at the same price, so NSE and BSE look alike. */
    private State seed(String key) {
        String symbol = key.substring(key.indexOf(':') + 1);
        int hash = Math.abs(symbol.hashCode());
        BigDecimal base = BigDecimal.valueOf(100 + (hash % 3900)).setScale(2, RoundingMode.HALF_UP);
        return new State(base, base, base, base, base, 10_000L + hash % 90_000);
    }

    private State step(State s) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double movePct = r.nextGaussian() * 0.15; // ~0.15% per tick
        BigDecimal last = s.last().multiply(BigDecimal.valueOf(1 + movePct / 100)).setScale(2, RoundingMode.HALF_UP);
        return new State(s.prevClose(), s.open(), s.high().max(last), s.low().min(last), last,
                s.volume() + r.nextLong(100, 5_000));
    }
}
