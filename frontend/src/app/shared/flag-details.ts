import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { StockFlag } from '../market/market.models';
import { ago } from './sort';

/** The headlines and price move behind a flag, each with its source, age and deciding word. */
@Component({
  selector: 'app-flag-details',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let f = flag();
    <h4 [class]="f.level === 'GOOD' ? 'pos' : f.level === 'BAD' ? 'neg' : 'warn'">
      {{ f.level === 'GOOD' ? 'Green flag' : f.level === 'BAD' ? 'Red flag' : 'Mixed signals' }}
      <span class="when">checked {{ ago(f.checkedAt) }}</span>
    </h4>
    <ul>
      @for (r of f.reasons; track r.text) {
        <li>
          <span
            class="dir"
            [class.pos]="r.sentiment > 0"
            [class.neg]="r.sentiment < 0"
            aria-hidden="true"
          >
            {{ r.sentiment > 0 ? '▲' : '▼' }}
          </span>
          <span>
            @if (r.url) {
              <a [href]="r.url" target="_blank" rel="noopener noreferrer">{{ r.text }}</a>
            } @else {
              {{ r.text }}
            }
            <small>
              @if (r.source) {
                {{ r.source }} ·
              }
              {{ ago(r.publishedAt) }}
              @if (r.term) {
                · matched “{{ r.term }}”
              }
            </small>
          </span>
        </li>
      }
    </ul>
  `,
  styles: `
    h4 {
      margin: 0 0 8px;
      font-size: 13px;
      display: flex;
      gap: 8px;
      align-items: baseline;
    }
    .when {
      font-weight: 400;
      color: var(--muted);
      font-size: 12px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      gap: 8px;
    }
    li {
      display: grid;
      grid-template-columns: 14px 1fr;
      gap: 6px;
      line-height: 1.45;
    }
    .dir {
      font-size: 10px;
      padding-top: 3px;
    }
    a {
      color: var(--text);
      text-decoration: none;
    }
    a:hover {
      text-decoration: underline;
    }
    small {
      display: block;
      color: var(--muted);
      font-size: 12px;
    }
    .warn {
      color: var(--warn);
    }
  `,
})
export class FlagDetails {
  readonly flag = input.required<StockFlag>();
  protected readonly ago = ago;
}
