import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * A slim bar from stop-loss (red end) to target (green end) with a marker at the current
 * price, so the downside and upside of a pick read at a glance.
 */
@Component({
  selector: 'app-price-range',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bar" role="img" [attr.aria-label]="label()">
      <span class="down" [style.width.%]="pos()"></span>
      <span class="up" [style.width.%]="100 - pos()"></span>
      <span class="mark" [style.left.%]="pos()"></span>
    </div>
  `,
  styles: `
    :host {
      display: block;
      width: 100%;
      min-width: 72px;
    }
    .bar {
      position: relative;
      display: flex;
      height: 6px;
      border-radius: 3px;
      overflow: visible;
    }
    .down {
      background: var(--down-line);
      border-radius: 3px 0 0 3px;
    }
    .up {
      background: var(--up-line);
      border-radius: 0 3px 3px 0;
    }
    .mark {
      position: absolute;
      top: -3px;
      width: 3px;
      height: 12px;
      margin-left: -1.5px;
      border-radius: 2px;
      background: var(--text);
    }
  `,
})
export class PriceRange {
  readonly stop = input.required<number>();
  readonly price = input.required<number>();
  readonly target = input.required<number>();

  /** Where the price sits between stop (0%) and target (100%), clamped to the bar. */
  protected readonly pos = computed(() => {
    const span = this.target() - this.stop();
    if (span <= 0) return 50;
    return Math.min(100, Math.max(0, ((this.price() - this.stop()) / span) * 100));
  });

  protected readonly label = computed(
    () =>
      `Price ${this.price().toFixed(2)}, stop-loss ${this.stop().toFixed(2)}, target ${this.target().toFixed(2)}`,
  );
}
