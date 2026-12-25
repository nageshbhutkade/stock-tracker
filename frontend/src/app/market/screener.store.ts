import { DestroyRef, Injectable, computed, inject, signal } from '@angular/core';
import { BacktestReport, PaperTradeReport, ScreenerOverview, StockFlag } from './market.models';
import { MarketService } from './market.service';

/** How often to re-check news flags. The backend refreshes them every 15 minutes. */
const FLAG_POLL_MS = 5 * 60_000;
/** The backtest runs daily and paper trades update after the close: a slow poll is plenty. */
const SLOW_POLL_MS = 15 * 60_000;
/** While a scan is running, how often to ask whether it has finished. */
const SCAN_POLL_MS = 2_500;

/**
 * Screener results and news flags, shared by every panel. One request fetches all indexes
 * and horizons; while the backend is scanning it is polled until the scan finishes.
 */
@Injectable({ providedIn: 'root' })
export class ScreenerStore {
  private readonly market = inject(MarketService);

  readonly overview = signal<ScreenerOverview | null>(null);
  readonly flags = signal<Record<string, StockFlag>>({});
  readonly backtest = signal<BacktestReport | null>(null);
  readonly paperTrades = signal<PaperTradeReport | null>(null);
  /** Set when the backend can't be reached. */
  readonly offline = signal(false);
  /** True while a scan is running, including one the user just asked for. */
  readonly scanning = computed(() => this.requested() || (this.overview()?.scanning ?? true));

  private readonly requested = signal(false);
  private scanTimer?: ReturnType<typeof setTimeout>;
  private readonly flagTimer: ReturnType<typeof setInterval>;
  private readonly slowTimer: ReturnType<typeof setInterval>;
  private backtestTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    this.load();
    this.loadFlags();
    this.loadSlow();
    this.flagTimer = setInterval(() => this.loadFlags(), FLAG_POLL_MS);
    this.slowTimer = setInterval(() => this.loadSlow(), SLOW_POLL_MS);
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.scanTimer);
      clearTimeout(this.backtestTimer);
      clearInterval(this.flagTimer);
      clearInterval(this.slowTimer);
    });
  }

  /** Ask for a fresh scan now. */
  rescan(): void {
    this.requested.set(true);
    this.market.rescan().subscribe({
      next: () => this.schedule(),
      error: () => this.requested.set(false),
    });
  }

  private load(): void {
    this.market.screener().subscribe({
      next: (o) => {
        this.offline.set(false);
        // The first answer after a rescan request can still be the old, finished result.
        if (this.requested() && !o.scanning) {
          this.requested.set(false);
          this.loadFlags();
        }
        this.overview.set(o);
        if (o.scanning || this.requested()) this.schedule();
      },
      error: () => {
        this.offline.set(true);
        this.requested.set(false);
        this.scanTimer = setTimeout(() => this.load(), 10_000);
      },
    });
  }

  private schedule(): void {
    clearTimeout(this.scanTimer);
    this.scanTimer = setTimeout(() => this.load(), SCAN_POLL_MS);
  }

  /** Backtest and paper trades. The first backtest takes about a minute, so check back until it is ready. */
  private loadSlow(): void {
    this.market.setupBacktest().subscribe({
      next: (b) => {
        this.backtest.set(b);
        clearTimeout(this.backtestTimer);
        if (b.status === 'running') this.backtestTimer = setTimeout(() => this.loadSlow(), 20_000);
      },
      error: () => {},
    });
    this.market.paperTrades().subscribe({ next: (p) => this.paperTrades.set(p), error: () => {} });
  }

  private loadFlags(): void {
    this.market.flags().subscribe({ next: (f) => this.flags.set(f), error: () => {} });
  }
}
