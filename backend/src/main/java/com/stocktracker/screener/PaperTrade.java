package com.stocktracker.screener;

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
import java.time.LocalDate;

/**
 * One "ready to buy" suggestion, recorded at the close of its signal day and followed with the backtest's rules
 * (see {@link SetupBacktest#follow}). No real money: it shows how the dashboard's suggestions actually turn out.
 */
@Entity
@Table(name = "paper_trade",
        uniqueConstraints = @UniqueConstraint(columnNames = {"universe", "horizon", "instrument_key", "signal_day"}))
public class PaperTrade {

    /** WAITING for the next open; MISSED when it gapped away; OPEN; or closed at its TARGET, STOP or TIME limit. */
    public enum Status { WAITING, MISSED, OPEN, TARGET, STOP, TIME }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private IndexUniverse universe;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Horizon horizon;

    @Column(name = "instrument_key", nullable = false, length = 60)
    private String instrumentKey;

    @Column(nullable = false, length = 40)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private SwingSetup.Setup setup;

    @Column(name = "signal_day", nullable = false)
    private LocalDate signalDay;

    private double signalPrice;
    private double buyLow;
    private double buyHigh;
    private double stopLoss;
    private double target;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Status status;

    private LocalDate entryDay;
    private Double entryPrice;
    private LocalDate exitDay;
    private Double exitPrice;
    /** Latest close while open, the exit price once closed. */
    private Double lastPrice;
    private int daysHeld;
    /** Result in multiples of the planned risk, after costs (current value while open). */
    private Double resultR;
    /** % result after costs (current value while open). */
    private Double returnPct;

    @Column(nullable = false)
    private Instant createdAt;
    private Instant updatedAt;

    protected PaperTrade() {
    }

    PaperTrade(IndexUniverse universe, Horizon horizon, ScreenerService.Pick p, LocalDate signalDay) {
        this.universe = universe;
        this.horizon = horizon;
        this.instrumentKey = p.key();
        this.symbol = p.symbol();
        this.setup = p.setup();
        this.signalDay = signalDay;
        this.signalPrice = p.price();
        this.buyLow = p.buyLow();
        this.buyHigh = p.buyHigh();
        this.stopLoss = p.stopLoss();
        this.target = p.target();
        this.status = Status.WAITING;
        this.createdAt = Instant.now();
    }

    /** Applies the latest progress. Dates are those of the entry and latest bars. */
    void apply(SetupBacktest.Progress g, LocalDate firstBarDay, LocalDate lastBarDay) {
        updatedAt = Instant.now();
        switch (g.state()) {
            case WAITING -> status = Status.WAITING;
            case MISSED -> status = Status.MISSED;
            case OPEN, CLOSED -> {
                entryDay = firstBarDay;
                entryPrice = g.entry();
                lastPrice = g.exitPrice();
                daysHeld = g.days();
                resultR = SetupBacktest.r(g.entry(), g.exitPrice(), stopLoss);
                returnPct = SetupBacktest.returnPct(g.entry(), g.exitPrice());
                if (g.state() == SetupBacktest.State.OPEN) {
                    status = Status.OPEN;
                } else {
                    status = Status.valueOf(g.exit().name());
                    exitDay = lastBarDay;
                    exitPrice = g.exitPrice();
                }
            }
        }
    }

    boolean active() {
        return status == Status.WAITING || status == Status.OPEN;
    }

    boolean closed() {
        return status == Status.TARGET || status == Status.STOP || status == Status.TIME;
    }

    public Long getId() { return id; }
    public IndexUniverse getUniverse() { return universe; }
    public Horizon getHorizon() { return horizon; }
    public String getInstrumentKey() { return instrumentKey; }
    public String getSymbol() { return symbol; }
    public SwingSetup.Setup getSetup() { return setup; }
    public LocalDate getSignalDay() { return signalDay; }
    public double getSignalPrice() { return signalPrice; }
    public double getBuyLow() { return buyLow; }
    public double getBuyHigh() { return buyHigh; }
    public double getStopLoss() { return stopLoss; }
    public double getTarget() { return target; }
    public Status getStatus() { return status; }
    public LocalDate getEntryDay() { return entryDay; }
    public Double getEntryPrice() { return entryPrice; }
    public LocalDate getExitDay() { return exitDay; }
    public Double getExitPrice() { return exitPrice; }
    public Double getLastPrice() { return lastPrice; }
    public int getDaysHeld() { return daysHeld; }
    public Double getResultR() { return resultR; }
    public Double getReturnPct() { return returnPct; }
}
