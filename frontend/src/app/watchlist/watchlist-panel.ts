import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Exchange, Quote, WatchlistEntry } from '../market/market.models';
import { MarketService } from '../market/market.service';
import { ScreenerStore } from '../market/screener.store';
import { WatchlistStore } from '../market/watchlist.store';
import { FlagBadge } from '../shared/flag-badge';
import { FlagDetails } from '../shared/flag-details';
import { SortState, ariaSort, arrow, compare, toggleSort } from '../shared/sort';

type RowSort = 'symbol' | 'flag' | 'price' | 'change';

interface Row {
  entry: WatchlistEntry;
  quote: Quote | null;
  tick: 'up' | 'down' | '';
}

/** Stocks the user follows, with live prices and news flags. */
@Component({
  selector: 'app-watchlist-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DecimalPipe, FlagBadge, FlagDetails],
  templateUrl: './watchlist-panel.html',
  styleUrl: './watchlist-panel.scss',
})
export class WatchlistPanel {
  protected readonly list = inject(WatchlistStore);
  protected readonly screener = inject(ScreenerStore);
  private readonly market = inject(MarketService);

  protected exchange: Exchange = 'NSE';
  protected symbol = '';
  protected readonly adding = signal(false);
  protected readonly expanded = signal<string | null>(null);
  protected readonly sort = signal<SortState<RowSort> | null>(null);

  private previous: Record<string, number> = {};

  protected readonly rows = computed<Row[]>(() => {
    const quotes = this.market.quotes();
    const rows = this.list.entries().map((entry) => {
      const quote = quotes[entry.key] ?? entry.quote;
      const price = quote?.lastPrice ?? null;
      const before = this.previous[entry.key];
      const tick: Row['tick'] =
        price == null || before == null || price === before ? '' : price > before ? 'up' : 'down';
      if (price != null) this.previous[entry.key] = price;
      return { entry, quote, tick };
    });
    const s = this.sort();
    if (!s) return rows;
    const flags = this.screener.flags();
    const value = (r: Row): number | string | null => {
      switch (s.by) {
        case 'symbol':
          return r.entry.symbol;
        case 'flag':
          return flags[r.entry.key]?.score ?? 0;
        case 'price':
          return r.quote?.lastPrice ?? null;
        default:
          return r.quote?.changePercent ?? null;
      }
    };
    return rows.sort((a, b) => compare(value(a), value(b), s.dir));
  });

  protected readonly arrow = (by: RowSort) => arrow(this.sort, by);
  protected readonly ariaSort = (by: RowSort) => ariaSort(this.sort, by);

  protected sortBy(by: RowSort): void {
    toggleSort(this.sort, by, ['symbol']);
  }

  protected toggle(key: string): void {
    if (!this.screener.flags()[key]) return;
    this.expanded.set(this.expanded() === key ? null : key);
  }

  protected add(): void {
    this.adding.set(true);
    this.list.add(this.exchange, this.symbol, (ok) => {
      this.adding.set(false);
      if (ok) this.symbol = '';
    });
  }

  protected remove(entry: WatchlistEntry, event: Event): void {
    event.stopPropagation();
    this.list.remove(entry);
  }
}
