import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Exchange, WatchlistEntry } from './market.models';
import { MarketService } from './market.service';

/** The user's watchlist, shared by the watchlist panel and the "+ Watch" buttons on picks. */
@Injectable({ providedIn: 'root' })
export class WatchlistStore {
  private readonly market = inject(MarketService);

  readonly entries = signal<WatchlistEntry[]>([]);
  readonly error = signal<string | null>(null);
  readonly loaded = signal(false);
  readonly keys = computed<ReadonlySet<string>>(() => new Set(this.entries().map((e) => e.key)));

  constructor() {
    this.market.watchlist().subscribe({
      next: (list) => {
        this.entries.set(list);
        this.market.applyTicks(list.flatMap((e) => (e.quote ? [e.quote] : [])));
        this.loaded.set(true);
      },
      error: () => this.error.set('Cannot reach the backend. Is Spring Boot running on port 8080?'),
    });
  }

  /** Adds a stock; resolves to true on success so a form can clear itself. */
  add(exchange: Exchange, rawSymbol: string, done?: (ok: boolean) => void): void {
    const symbol = rawSymbol.trim().toUpperCase();
    if (!symbol) return;
    this.error.set(null);
    this.market.add(exchange, symbol).subscribe({
      next: (entry) => {
        this.entries.update((list) => [...list, entry]);
        if (entry.quote) this.market.applyTicks([entry.quote]);
        done?.(true);
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(
          e.status === 409
            ? `${exchange}:${symbol} is already on your watchlist.`
            : e.status === 404
              ? `${exchange}:${symbol} was not found. Check the symbol (e.g. SBIN, TATAMOTORS).`
              : 'Could not add that stock.',
        );
        done?.(false);
      },
    });
  }

  remove(entry: WatchlistEntry): void {
    this.market
      .remove(entry.id)
      .subscribe(() => this.entries.update((list) => list.filter((e) => e.id !== entry.id)));
  }
}
