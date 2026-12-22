import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { Horizon, ScreenerPick, Universe } from '../market/market.models';
import { MarketService } from '../market/market.service';
import { ScreenerStore } from '../market/screener.store';
import { WatchlistStore } from '../market/watchlist.store';
import { FlagBadge } from '../shared/flag-badge';
import { FlagDetails } from '../shared/flag-details';
import { PriceRange } from '../shared/price-range';
import { SortState, ariaSort, arrow, compare, toggleSort } from '../shared/sort';

type PickSort =
  'rank' | 'symbol' | 'flag' | 'price' | 'upside' | 'hitRate' | 'trend' | 'volatility' | 'risk';

/** `param` is the value kept in the address bar, e.g. ?index=midcap&hold=monthly. */
const UNIVERSES: { id: Universe; param: string; label: string; hint: string }[] = [
  { id: 'NIFTY50', param: 'nifty50', label: 'Nifty 50', hint: 'Large caps' },
  { id: 'MIDCAP_SELECT', param: 'midcap', label: 'Midcap Select', hint: 'Nifty Midcap Select' },
];
const HORIZONS: { id: Horizon; param: string; label: string; hint: string }[] = [
  { id: 'WEEKLY', param: 'weekly', label: 'Weekly', hint: '~1 week · +3%' },
  { id: 'MONTHLY', param: 'monthly', label: 'Monthly', hint: '~1 month · +6%' },
];

/** Ranked picks for the chosen index and holding period, with news flags and the reasons behind each. */
@Component({
  selector: 'app-picks-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DecimalPipe, DatePipe, FlagBadge, FlagDetails, PriceRange],
  templateUrl: './picks-panel.html',
  styleUrl: './picks-panel.scss',
})
export class PicksPanel {
  protected readonly store = inject(ScreenerStore);
  protected readonly watchlist = inject(WatchlistStore);
  private readonly market = inject(MarketService);
  private readonly router = inject(Router);
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;

  protected readonly universes = UNIVERSES;
  protected readonly horizons = HORIZONS;
  protected readonly universe = signal<Universe>(
    UNIVERSES.find((u) => u.param === this.query.get('index'))?.id ?? 'NIFTY50',
  );
  protected readonly horizon = signal<Horizon>(
    HORIZONS.find((h) => h.param === this.query.get('hold'))?.id ?? 'WEEKLY',
  );
  protected readonly expanded = signal<string | null>(null);
  protected readonly sort = signal<SortState<PickSort> | null>({ by: 'rank', dir: 'asc' });
  protected readonly skeleton = [1, 2, 3, 4, 5];

  protected readonly result = computed(
    () => this.store.overview()?.results[this.universe()]?.[this.horizon()] ?? null,
  );
  protected readonly weekly = computed(() => this.horizon() === 'WEEKLY');

  /** Flagged picks per index/horizon, for the badges on the switches. */
  protected readonly flagCount = computed(() => {
    const o = this.store.overview();
    const flags = this.store.flags();
    const count = (u: Universe, h?: Horizon) => {
      const keys = new Set<string>();
      for (const hz of h ? [h] : (['WEEKLY', 'MONTHLY'] as Horizon[])) {
        o?.results[u]?.[hz]?.picks.forEach((p) => flags[p.key] && keys.add(p.key));
      }
      return keys.size;
    };
    return {
      NIFTY50: count('NIFTY50'),
      MIDCAP_SELECT: count('MIDCAP_SELECT'),
      WEEKLY: count(this.universe(), 'WEEKLY'),
      MONTHLY: count(this.universe(), 'MONTHLY'),
    } as Record<Universe | Horizon, number>;
  });

  /** Headline numbers for the selected tab. */
  protected readonly summary = computed(() => {
    const r = this.result();
    const picks = r?.picks ?? [];
    const flags = this.store.flags();
    const avg = (f: (p: ScreenerPick) => number) =>
      picks.length ? picks.reduce((s, p) => s + f(p), 0) / picks.length : null;
    return {
      passed: r?.passed ?? 0,
      scanned: r?.scanned ?? 0,
      hitRate: avg((p) => p.hitRate),
      rewardToRisk: avg((p) => p.rewardToRisk),
      good: picks.filter((p) => flags[p.key]?.level === 'GOOD').length,
      bad: picks.filter((p) => flags[p.key]?.level === 'BAD').length,
    };
  });

  protected readonly picks = computed(() => {
    const list = [...(this.result()?.picks ?? [])];
    const s = this.sort();
    if (!s) return list;
    const flags = this.store.flags();
    const weekly = this.weekly();
    const value = (p: ScreenerPick): number | string => {
      switch (s.by) {
        case 'symbol':
          return p.symbol;
        case 'flag':
          return flags[p.key]?.score ?? 0;
        case 'price':
          return this.livePrice(p);
        case 'upside':
          return this.upside(p);
        case 'trend':
          return weekly ? p.return1m : p.return6m;
        case 'risk':
          return p.risk === 'Low' ? 0 : 1;
        default:
          return p[s.by];
      }
    };
    return list.sort((a, b) => compare(value(a), value(b), s.dir) || a.rank - b.rank);
  });

  protected readonly arrow = (by: PickSort) => arrow(this.sort, by);
  protected readonly ariaSort = (by: PickSort) => ariaSort(this.sort, by);

  protected sortBy(by: PickSort): void {
    toggleSort(this.sort, by, ['rank', 'symbol', 'volatility', 'risk']);
  }

  protected setUniverse(u: Universe): void {
    this.universe.set(u);
    this.changedTab();
  }

  protected setHorizon(h: Horizon): void {
    this.horizon.set(h);
    this.changedTab();
  }

  /** Collapse any open row and keep the tab in the address bar, so refresh and bookmarks keep it. */
  private changedTab(): void {
    this.expanded.set(null);
    const index = UNIVERSES.find((x) => x.id === this.universe())!.param;
    const hold = HORIZONS.find((x) => x.id === this.horizon())!.param;
    this.router.navigate([], { queryParams: { index, hold }, replaceUrl: true });
  }

  protected toggle(key: string): void {
    this.expanded.set(this.expanded() === key ? null : key);
  }

  /** Live tick if the stock is on the watchlist, else the price from the scan. */
  protected livePrice(p: ScreenerPick): number {
    return this.market.quotes()[p.key]?.lastPrice ?? p.price;
  }

  /** % from the live price to the target. */
  protected upside(p: ScreenerPick): number {
    return (p.target / this.livePrice(p) - 1) * 100;
  }

  protected addToWatchlist(p: ScreenerPick, event: Event): void {
    event.stopPropagation();
    this.watchlist.add('NSE', p.symbol);
  }

  /** "Larsen & Toubro Ltd." → "Larsen & Toubro": the suffix adds nothing in a table. */
  protected shortName(name: string): string {
    return name.replace(/\s*(limited|ltd\.?)$/i, '');
  }
}
