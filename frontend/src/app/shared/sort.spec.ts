import { signal } from '@angular/core';
import { SortState, ariaSort, arrow, compare, toggleSort } from './sort';

describe('sort helpers', () => {
  it('compares numbers and strings both ways, missing values last', () => {
    expect([3, 1, 2].sort((a, b) => compare(a, b, 'asc'))).toEqual([1, 2, 3]);
    expect([3, 1, 2].sort((a, b) => compare(a, b, 'desc'))).toEqual([3, 2, 1]);
    expect(['TCS', 'INFY'].sort((a, b) => compare(a, b, 'asc'))).toEqual(['INFY', 'TCS']);
    expect([null, 2, 1].sort((a, b) => compare(a, b, 'desc'))).toEqual([2, 1, null]);
    expect([null, 2, 1].sort((a, b) => compare(a, b, 'asc'))).toEqual([1, 2, null]);
  });

  it('first click picks the natural direction, second click flips it', () => {
    const s = signal<SortState<'symbol' | 'price'> | null>(null);
    toggleSort(s, 'price', ['symbol']);
    expect(s()).toEqual({ by: 'price', dir: 'desc' });
    toggleSort(s, 'price', ['symbol']);
    expect(s()).toEqual({ by: 'price', dir: 'asc' });
    toggleSort(s, 'symbol', ['symbol']);
    expect(s()).toEqual({ by: 'symbol', dir: 'asc' });
    expect(arrow(s, 'symbol')).toBe('▲');
    expect(arrow(s, 'price')).toBe('');
    expect(ariaSort(s, 'symbol')).toBe('ascending');
  });
});
