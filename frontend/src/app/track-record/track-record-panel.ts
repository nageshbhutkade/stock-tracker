import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { PaperTradeStatus, SwingSetup } from '../market/market.models';
import { ScreenerStore } from '../market/screener.store';

const STATUS: Record<
  PaperTradeStatus,
  { label: string; tone: 'pos' | 'neg' | 'muted' | 'accent' }
> = {
  WAITING: { label: 'Waiting for open', tone: 'muted' },
  MISSED: { label: 'Missed: gapped away', tone: 'muted' },
  OPEN: { label: 'Open', tone: 'accent' },
  TARGET: { label: 'Target hit', tone: 'pos' },
  STOP: { label: 'Stopped out', tone: 'neg' },
  TIME: { label: 'Time exit', tone: 'muted' },
};

const SETUP: Record<SwingSetup, string> = {
  BREAKOUT: 'Breakout',
  PULLBACK: 'Pullback',
  RSI_BOUNCE: 'RSI bounce',
  WAIT: 'Wait',
};

/** The dashboard's own record: every "ready to buy" suggestion, followed like a real trade, no money involved. */
@Component({
  selector: 'app-track-record-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe],
  template: `
    <section class="card" aria-labelledby="track-title">
      <header class="head">
        <h2 id="track-title">Track record</h2>
        <p class="sub">
          Every "ready to buy" suggestion, recorded after the close and followed with the same rules
          as the backtest. No real money.
        </p>
      </header>

      @if (report(); as r) {
        @if (!r.trades.length) {
          <p class="notice">
            Nothing recorded yet. After each market close, picks that are ready to buy (in an up
            market) are saved here and followed until they hit the target, the stop or the time
            limit. Check back in a few weeks to see how the suggestions really do.
          </p>
        } @else {
          @let s = r.summary;
          <p class="totals">
            @if (s.closed) {
              <span
                ><b>{{ s.closed }}</b> closed · won <b>{{ s.winRate | number: '1.0-0' }}%</b> ·
                average
                <b [class.pos]="s.avgReturnPct > 0" [class.neg]="s.avgReturnPct < 0"
                  >{{ s.avgReturnPct > 0 ? '+' : '' }}{{ s.avgReturnPct | number: '1.2-2' }}%</b
                >
                per trade ({{ s.avgR > 0 ? '+' : '' }}{{ s.avgR | number: '1.2-2' }}R)</span
              >
            } @else {
              <span>No trade has closed yet.</span>
            }
            <span class="muted"
              >{{ s.open }} open · {{ s.waiting }} waiting · {{ s.missed }} missed</span
            >
          </p>
          @if (s.closed && s.closed < 30) {
            <p class="muted small">
              Fewer than 30 closed trades: too few to judge yet. Results this early are mostly luck.
            </p>
          }
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Stock</th>
                  <th>Setup</th>
                  <th>Signal</th>
                  <th class="num">Bought</th>
                  <th class="num">Stop · target</th>
                  <th>Status</th>
                  <th class="num">Result</th>
                </tr>
              </thead>
              <tbody>
                @for (t of r.trades; track t.id) {
                  <tr>
                    <td>
                      <span class="strong">{{ t.symbol }}</span>
                      <small class="block muted"
                        >{{ t.universe === 'NIFTY50' ? 'Nifty 50' : 'Midcap' }} ·
                        {{ t.horizon === 'WEEKLY' ? 'weekly' : 'monthly' }}</small
                      >
                    </td>
                    <td>{{ setup[t.setup] }}</td>
                    <td>{{ day(t.signalDay) | date: 'd MMM' }}</td>
                    <td class="num">
                      @if (t.entryPrice != null) {
                        ₹{{ t.entryPrice | number: '1.2-2' }}
                        <small class="block muted">{{ day(t.entryDay!) | date: 'd MMM' }}</small>
                      } @else {
                        <span class="muted"
                          >zone ₹{{ t.buyLow | number: '1.0-0' }}–{{
                            t.buyHigh | number: '1.0-0'
                          }}</span
                        >
                      }
                    </td>
                    <td class="num">
                      <span class="neg">₹{{ t.stopLoss | number: '1.0-0' }}</span> ·
                      <span class="pos">₹{{ t.target | number: '1.0-0' }}</span>
                    </td>
                    <td>
                      <span class="status" [class]="'status ' + status[t.status].tone">{{
                        status[t.status].label
                      }}</span>
                      @if (t.daysHeld) {
                        <small class="block muted"
                          >{{ t.daysHeld }} day{{ t.daysHeld === 1 ? '' : 's' }}</small
                        >
                      }
                    </td>
                    <td class="num">
                      @if (t.returnPct != null) {
                        <span
                          class="strong"
                          [class.pos]="t.returnPct > 0"
                          [class.neg]="t.returnPct < 0"
                          >{{ t.returnPct > 0 ? '+' : ''
                          }}{{ t.returnPct | number: '1.2-2' }}%</span
                        >
                        <small class="block muted"
                          >{{ t.resultR! > 0 ? '+' : '' }}{{ t.resultR | number: '1.2-2' }}R{{
                            t.status === 'OPEN' ? ' so far' : ''
                          }}</small
                        >
                      } @else {
                        <span class="muted">–</span>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      } @else {
        <p class="muted">Loading…</p>
      }
    </section>
  `,
  styles: `
    .head {
      margin-bottom: 12px;
    }
    .totals {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 6px 16px;
      margin: 0 0 10px;
      font-size: 13px;
      b {
        color: var(--text);
      }
    }
    .small {
      font-size: 12px;
      margin: 0 0 10px;
    }
    .status {
      font-size: 12px;
      padding: 2px 8px;
      border-radius: 999px;
      border: 1px solid var(--line);
      white-space: nowrap;
      &.pos {
        border-color: var(--up-line);
      }
      &.neg {
        border-color: var(--down-line);
      }
      &.accent {
        color: var(--accent);
      }
    }
  `,
})
export class TrackRecordPanel {
  private readonly store = inject(ScreenerStore);

  protected readonly report = computed(() => this.store.paperTrades());
  protected readonly status = STATUS;
  protected readonly setup = SETUP;

  /** "2026-12-24" → a Date for the date pipe. */
  protected day(iso: string): Date {
    return new Date(iso + 'T00:00:00');
  }
}
