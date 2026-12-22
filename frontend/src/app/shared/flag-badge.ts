import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StockFlag } from '../market/market.models';

/** Green / red / amber pill for a stock's news flag, or a quiet dash when there is none. */
@Component({
  selector: 'app-flag-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (flag(); as f) {
      <span class="flag" [class]="tone()" [title]="f.summary">
        <span class="icon" aria-hidden="true">{{ icon() }}</span>{{ label() }}
      </span>
    } @else {
      <span class="none" aria-label="No notable news">—</span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
    }
    .flag {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      white-space: nowrap;
      font-size: 12px;
      font-weight: 500;
      padding: 3px 9px 3px 7px;
      border-radius: 999px;
      border: 1px solid;
    }
    .icon {
      font-size: 9px;
    }
    .good {
      color: var(--up);
      border-color: var(--up-line);
      background: var(--up-bg);
    }
    .bad {
      color: var(--down);
      border-color: var(--down-line);
      background: var(--down-bg);
    }
    .mixed {
      color: var(--warn);
      border-color: var(--warn-line);
      background: var(--warn-bg);
    }
    .none {
      color: var(--faint);
    }
  `,
})
export class FlagBadge {
  readonly flag = input<StockFlag | undefined>();

  protected readonly tone = computed(() => {
    const l = this.flag()?.level;
    return 'flag ' + (l === 'GOOD' ? 'good' : l === 'BAD' ? 'bad' : 'mixed');
  });
  protected readonly icon = computed(() =>
    this.flag()?.level === 'GOOD' ? '▲' : this.flag()?.level === 'BAD' ? '▼' : '◆',
  );
  protected readonly label = computed(() =>
    this.flag()?.level === 'GOOD'
      ? 'Good news'
      : this.flag()?.level === 'BAD'
        ? 'Bad news'
        : 'Mixed',
  );
}
