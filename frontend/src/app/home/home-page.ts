import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { AuthStore } from '../market/auth';
import { MarketService } from '../market/market.service';
import { PicksPanel } from '../picks/picks-panel';
import { WatchlistPanel } from '../watchlist/watchlist-panel';

/** The app's one page: header with market status, the picks, then the watchlist. */
@Component({
  selector: 'app-home-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PicksPanel, WatchlistPanel, FormsModule],
  template: `
    <header class="topbar">
      <div class="brand">
        <span class="logo" aria-hidden="true">
          <svg viewBox="0 0 24 24" width="18" height="18">
            <path
              d="M3 17l6-6 4 4 8-8"
              fill="none"
              stroke="currentColor"
              stroke-width="2.4"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </span>
        <div>
          <h1>Stock Tracker</h1>
          <p class="sub">Swing-trade picks for NSE · weekly &amp; monthly holds</p>
        </div>
      </div>
      <div class="badges">
        @if (status(); as s) {
          <span class="badge" [class.ok]="s.marketOpen"
            ><span class="dot"></span>{{ s.marketOpen ? 'Market open' : 'Market closed' }}</span
          >
          <span
            class="badge"
            [title]="
              s.provider === 'yahoo'
                ? 'Free Yahoo Finance prices; can lag the exchange by a few minutes'
                : 'Market data source'
            "
          >
            {{ s.provider === 'yahoo' ? 'Yahoo · may be delayed' : 'Data: ' + s.provider }}
          </span>
        }
        <span
          class="badge"
          [class.ok]="market.connection() === 'live'"
          [class.bad]="market.connection() === 'offline'"
        >
          <span class="dot pulse"></span
          >{{
            market.connection() === 'live'
              ? 'Live'
              : market.connection() === 'offline'
                ? 'Offline'
                : 'Connecting'
          }}
        </span>
        @if (auth.key()) {
          <button
            type="button"
            class="badge lock"
            (click)="auth.lock()"
            title="Forget the password on this browser"
          >
            Lock
          </button>
        }
      </div>
    </header>
    @if (auth.locked()) {
      <main class="unlock">
        <form class="card" (ngSubmit)="auth.unlock(password)">
          <h2>Enter password</h2>
          <p class="sub">This tracker is private. The password is saved in this browser only.</p>
          @if (auth.rejected()) {
            <p class="notice bad" role="alert">That password didn't work. Try again.</p>
          }
          <input
            name="password"
            type="password"
            [(ngModel)]="password"
            autocomplete="current-password"
            aria-label="Password"
            placeholder="Password"
            autofocus
          />
          <button type="submit" class="btn primary" [disabled]="!password">Unlock</button>
        </form>
      </main>
    } @else {
      <main class="layout">
        <app-picks-panel />
        <app-watchlist-panel />
      </main>
    }
    <footer class="foot">For personal tracking only. Not investment advice.</footer>
  `,
  styles: `
    :host {
      display: block;
      min-height: 100vh;
    }
    .topbar {
      position: sticky;
      top: 0;
      z-index: 10;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
      padding: 12px 24px;
      border-bottom: 1px solid var(--line);
      background: color-mix(in srgb, var(--panel) 88%, transparent);
      backdrop-filter: blur(10px);
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .logo {
      display: grid;
      place-items: center;
      width: 34px;
      height: 34px;
      border-radius: 9px;
      color: #fff;
      background: linear-gradient(135deg, var(--up), var(--accent));
    }
    h1 {
      margin: 0;
      font-size: 16px;
      letter-spacing: -0.01em;
    }
    .badges {
      display: flex;
      gap: 6px;
      flex-wrap: wrap;
    }
    .badge {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 4px 10px;
      border-radius: 999px;
      border: 1px solid var(--line);
      color: var(--muted);
      font-size: 12px;
    }
    .badge.ok {
      color: var(--up);
      border-color: var(--up-line);
    }
    .badge.bad {
      color: var(--down);
      border-color: var(--down-line);
    }
    .dot {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: currentColor;
    }
    .ok .pulse {
      animation: pulse 2s ease-in-out infinite;
    }
    @keyframes pulse {
      50% {
        opacity: 0.35;
      }
    }
    .layout {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 20px;
      padding: 24px;
      max-width: 1280px;
      margin: 0 auto;
    }
    .lock {
      cursor: pointer;
      background: none;
      font: inherit;
      font-size: 12px;
    }
    .lock:hover {
      color: var(--text);
    }
    .unlock {
      display: grid;
      place-items: center;
      padding: 12vh 16px;
    }
    .unlock form {
      display: grid;
      gap: 12px;
      width: min(360px, 100%);
    }
    .foot {
      text-align: center;
      color: var(--faint);
      font-size: 12px;
      padding: 8px 16px 24px;
    }
    @media (max-width: 700px) {
      .topbar {
        padding: 10px 14px;
      }
      .layout {
        padding: 12px;
        gap: 14px;
      }
    }
  `,
})
export class HomePage {
  protected readonly market = inject(MarketService);
  protected readonly auth = inject(AuthStore);
  protected password = '';
  protected readonly status = toSignal(this.market.status().pipe(catchError(() => of(null))), {
    initialValue: null,
  });
}
