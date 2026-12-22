import { Signal, WritableSignal } from '@angular/core';

export type Dir = 'asc' | 'desc';
export interface SortState<K extends string> {
  by: K;
  dir: Dir;
}

/** Compare numbers or strings; missing values always sort last, whichever the direction. */
export function compare(
  a: number | string | null | undefined,
  b: number | string | null | undefined,
  dir: Dir,
): number {
  if (a == null) return b == null ? 0 : 1;
  if (b == null) return -1;
  const d = typeof a === 'string' ? a.localeCompare(b as string) : a - (b as number);
  return dir === 'asc' ? d : -d;
}

/**
 * Click a heading: sort by it; click again to flip. Keys in `ascFirst` start low-to-high
 * (names, rank, risk); the rest start high-to-low.
 */
export function toggleSort<K extends string>(
  state: WritableSignal<SortState<K> | null>,
  by: K,
  ascFirst: readonly K[],
): void {
  const cur = state();
  const first: Dir = ascFirst.includes(by) ? 'asc' : 'desc';
  state.set({ by, dir: cur?.by === by ? (cur.dir === 'asc' ? 'desc' : 'asc') : first });
}

/** ▲ / ▼ for the active heading. */
export function arrow<K extends string>(state: Signal<SortState<K> | null>, by: K): string {
  const s = state();
  return s?.by === by ? (s.dir === 'asc' ? '▲' : '▼') : '';
}

export function ariaSort<K extends string>(
  state: Signal<SortState<K> | null>,
  by: K,
): 'ascending' | 'descending' | 'none' {
  const s = state();
  return s?.by === by ? (s.dir === 'asc' ? 'ascending' : 'descending') : 'none';
}

/** "5h ago", "2d ago". */
export function ago(iso: string): string {
  const mins = Math.max(0, Math.round((Date.now() - Date.parse(iso)) / 60_000));
  if (mins < 60) return `${mins}m ago`;
  const hours = Math.round(mins / 60);
  return hours < 48 ? `${hours}h ago` : `${Math.round(hours / 24)}d ago`;
}
