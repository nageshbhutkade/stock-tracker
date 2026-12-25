import { HttpClient } from '@angular/common/http';
import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { Client } from '@stomp/stompjs';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { AuthStore } from './auth';
import {
  BacktestReport,
  ConnectionState,
  Exchange,
  MarketStatus,
  PaperTradeReport,
  Quote,
  ScreenerOverview,
  StockFlag,
  WatchlistEntry,
} from './market.models';

/** Talks to the Spring Boot API and keeps the latest live quote per stock in a signal. */
@Injectable({ providedIn: 'root' })
export class MarketService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.apiUrl}/api`;

  /** Latest quote by key, e.g. "NSE:RELIANCE". */
  readonly quotes = signal<Record<string, Quote>>({});
  readonly connection = signal<ConnectionState>('connecting');

  /** Callbacks that receive every batch of ticks (used by the chart). */
  private readonly listeners = new Set<(quotes: Quote[]) => void>();
  private readonly auth = inject(AuthStore);
  private readonly client = new Client({
    // Browsers can't send headers on a WebSocket, so the password rides in the URL (over wss).
    brokerURL: this.wsUrl(),
    reconnectDelay: 5000,
    onConnect: () => {
      this.connection.set('live');
      this.client.subscribe('/topic/quotes', (msg) =>
        this.applyTicks(JSON.parse(msg.body) as Quote[]),
      );
    },
    onWebSocketClose: () => this.connection.set('offline'),
  });

  constructor() {
    this.client.activate();
    inject(DestroyRef).onDestroy(() => this.client.deactivate());
  }

  private wsUrl(): string {
    const key = this.auth.key();
    return key ? `${environment.wsUrl}?key=${encodeURIComponent(key)}` : environment.wsUrl;
  }

  watchlist(): Observable<WatchlistEntry[]> {
    return this.http.get<WatchlistEntry[]>(`${this.api}/watchlist`);
  }

  add(exchange: Exchange, symbol: string): Observable<WatchlistEntry> {
    return this.http.post<WatchlistEntry>(`${this.api}/watchlist`, { exchange, symbol });
  }

  remove(id: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/watchlist/${id}`);
  }

  /** Latest ranked picks from the backend screener. */
  screener(): Observable<ScreenerOverview> {
    return this.http.get<ScreenerOverview>(`${this.api}/screener/all`);
  }

  /** Green/red news flags by stock key; stocks with nothing notable are absent. */
  flags(): Observable<Record<string, StockFlag>> {
    return this.http.get<Record<string, StockFlag>>(`${this.api}/flags`);
  }

  /** How the swing setups did on 5 years of past prices (refreshed daily). */
  setupBacktest(): Observable<BacktestReport> {
    return this.http.get<BacktestReport>(`${this.api}/screener/backtest`);
  }

  /** The dashboard's own track record of "ready to buy" suggestions. */
  paperTrades(): Observable<PaperTradeReport> {
    return this.http.get<PaperTradeReport>(`${this.api}/screener/paper-trades`);
  }

  /** Ask the backend to re-scan now; poll screener() for the new result. */
  rescan(): Observable<void> {
    return this.http.post<void>(`${this.api}/screener/refresh`, null);
  }

  status(): Observable<MarketStatus> {
    return this.http.get<MarketStatus>(`${this.api}/status`);
  }

  onTicks(listener: (quotes: Quote[]) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  /** Merge quotes (from the REST list or a WebSocket tick) into the signal. */
  applyTicks(ticks: Quote[]): void {
    if (ticks.length === 0) return;
    this.quotes.update((current) => {
      const next = { ...current };
      for (const q of ticks) next[q.key] = q;
      return next;
    });
    this.listeners.forEach((l) => l(ticks));
  }
}
