# Stock Tracker

Personal live watchlist for NSE and BSE stocks. Angular frontend, Spring Boot backend, prices pushed live over WebSocket.
This is the starter for the plan in "Live stock tracker and weekly screener: plan". The weekly screener comes next.

```
Angular (port 4200)  ──REST /api──►  Spring Boot (port 8080)  ──►  MarketDataProvider
        ▲                                   │                       ├─ mock  (fake offline prices)
        └──── STOMP WebSocket /ws ◄─────────┘                       ├─ yahoo (free real prices, default)
                                                                    └─ groww (Groww Trade API, paid)
              topic /topic/quotes        H2 (dev) / PostgreSQL (prod)
```

## Run it locally

Needs Java 21, Maven, Node 22+.

```bash
# 1. Backend (free Yahoo Finance prices, no broker needed)
cd backend
mvn spring-boot:run

# 2. Frontend, in a second terminal
cd frontend
npm install
npm start
```

Open http://localhost:4200. Prices refresh every 5 seconds while the market is open. Add any symbol with the NSE/BSE picker.
The **Top picks** panel scans two indexes, **Nifty 50** and **Nifty Midcap Select** (the 25 stocks behind MIDCPNIFTY),
every 30 minutes (or on "Rescan") with 2 years of daily prices, about 7 seconds for all 75 stocks. Constituents come
from niftyindices.com (refreshed daily, with a bundled copy as fallback). Midcaps may swing up to 45% a year instead of
35%; otherwise the strategy is the same. Each index has two holding periods:

- **Weekly** (~1-2 weeks): price above its 20-day average and the 20-day above the 50-day, RSI 45-65,
  volatility under 35%, positive 1-month return. Ranked by 1-month return per unit of risk, how often it gained 3% in a
  week, 1-month drawdown and volatility.
- **Monthly** (~1 month): price above its 50-day average and the 50-day above the 200-day, RSI 40-68,
  volatility under 35%, positive 6-month return. Ranked by 6-month return per unit of risk, how often it gained 5% in a
  month, 6-month drawdown and volatility.

Each pick gets a **swing-trade plan**:

- **Setup:** *Breakout* (closed above its 20-day high on the weekly tab, or its 50-day high on monthly, on 1.5x normal
  volume), *Pullback* (dipped to its 20-day average in the last 3 days and is holding it), *RSI bounce* (RSI fell below
  45 and has turned up), or *Wait* (no setup yet).
- **Buy zone:** a price range. The live status shows whether the price is in the zone, above it (wait) or below it.
- **Stop-loss:** a quarter of the ATR below the recent swing low (10 days weekly, 20 days monthly), kept 1.5-6%
  (weekly) or 2.5-10% (monthly) from the entry.
- **Target:** entry plus 2x the risk. Reward:risk is recalculated from the live price, so a stock that has run past
  its zone shows a worse ratio. Click a row for the full trade plan.

**Tested, not assumed.** Once a day the backend replays these exact rules over 5 years of daily prices
(`/api/screener/backtest`): every past "ready to buy" pick is bought at the next open and sold at its stop, target or
holding limit (10 trading days weekly, 25 monthly), after 0.25% costs, and compared with holding every index stock over
the same days. Each tab shows the result in one line. In December 2026 the trades made a little less than the index
on every tab, so the page says so. Of the extra checks tested (market, sector, relative strength, volume, 200-day
average), only the **market check** helped consistently. When fewer than 60% of an index's stocks are above their
200-day average, nothing counts as ready to buy and the tab says "Market weak: no new trades".

**Track record.** After each close, the day's ready-to-buy picks (in an up market) are saved as paper trades and
followed with the same rules until they hit the target, the stop or the time limit. The panel shows each trade and the
running win rate and average result, so you can see how the suggestions do in today's market before using real money.

**News flags** (green / red / mixed) appear next to any listed stock (watchlist or either tab). Every 15 minutes the
backend reads the last 3 days of Google News headlines that name the company, skips market roundups and auto-generated
recaps, scores each headline from a list of finance terms, and adds any 3%+ move in a day. Only strong signals raise a
flag; click the row to see the headlines and the words that decided them.

The selected tab is kept in the address bar (e.g. `/?index=midcap&hold=monthly`), so refresh and bookmarks keep it.
On phones each pick becomes a card. If Google News rate-limits, news checks pause (15 min, doubling up to 2 h) and the
existing flags stay. This ranks past behaviour and reads headlines only; it cannot guarantee returns.

Yahoo's chart endpoint is free and needs no account, but it is unofficial and Indian prices can lag the exchange
by a few minutes. Set `MARKETDATA_PROVIDER=mock` to work offline with fake prices.

## Switch to real Groww prices

Groww's Trade API costs about Rs 499/month + GST (checked December 2026). Subscribe on Groww, create an API key, then:

```bash
# Windows PowerShell
$env:MARKETDATA_PROVIDER="groww"
$env:GROWW_ACCESS_TOKEN="<today's token from Groww>"
mvn spring-boot:run
```

or set `GROWW_API_KEY` and `GROWW_API_SECRET` instead (approve the key on Groww each day) and the app creates the token itself.
With Groww, quotes are only polled 09:00 to 15:45 IST on weekdays. Groww allows 300 quote calls a minute, so keep the
watchlist to about 20 stocks at the 5-second interval, or raise `MARKETDATA_POLL_INTERVAL`.

## Add another data source (e.g. a free one later)

Implement `backend/.../marketdata/MarketDataProvider` (two methods), register it as a bean when
`marketdata.provider` has its name (see `GrowwConfig`), and set `MARKETDATA_PROVIDER`. Nothing else changes.

## Tests

```bash
cd backend && mvn test          # 48 tests
cd frontend && npx ng test --watch=false   # 8 tests
```

## Deploy (free)

The frontend runs on Cloudflare Pages and the backend on an Oracle Cloud Always Free VM (Docker + Caddy with
automatic HTTPS), protected by a single password. Step-by-step guide: [deploy/DEPLOY.md](deploy/DEPLOY.md).

```bash
./deploy/configure.sh <vm-ip> <pages-project>    # once: writes deploy/.env with a random password
./deploy/deploy-backend.sh ~/.ssh/oracle.key     # build + ship backend to the VM
./deploy/deploy-frontend.sh <pages-project>      # build + publish frontend
```

## Project layout

```
backend/src/main/java/com/stocktracker/
  marketdata/   MarketDataProvider interface, Yahoo, Mock and Groww providers, Candle/Timeframe
  live/         QuotePoller (scheduled fetch + WebSocket push), QuoteCache, HistoryController, MarketHours
  screener/     StockAnalysis (trend/risk maths), Horizon (weekly/monthly rules), SwingSetup (entry setup, buy zone,
                stop and target), IndexUniverse + ConstituentService
                (Nifty 50, Midcap Select), ScreenerService (parallel scan), /api/screener/all
  news/         GoogleNewsClient, NewsSentiment (headline scoring), NewsService (flags), /api/flags
  watchlist/    Watchlist entity, REST API (/api/watchlist), first-run seed
  config/       WebSocket, CORS and the shared-password filter
frontend/src/app/
  market/       MarketService (REST + STOMP), ScreenerStore, WatchlistStore, models
  home/         Page shell: header with market status
  picks/        Picks panel: index and holding-period switches, summary tiles, ranked table / phone cards
  watchlist/    Watchlist panel with live prices
  shared/       Flag badge and details, stop→target bar, sort helpers
src/styles.scss Design tokens and shared table, button and form styles
```

For personal tracking only. Not investment advice.
