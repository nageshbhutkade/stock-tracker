export type Exchange = 'NSE' | 'BSE';

export interface Quote {
  key: string;
  exchange: Exchange;
  symbol: string;
  lastPrice: number | null;
  change: number | null;
  changePercent: number | null;
  open: number | null;
  high: number | null;
  low: number | null;
  previousClose: number | null;
  volume: number | null;
  week52High: number | null;
  week52Low: number | null;
  timestamp: string;
  source: string;
}

export interface WatchlistEntry {
  id: number;
  exchange: Exchange;
  symbol: string;
  key: string;
  addedAt: string;
  quote: Quote | null;
}

export interface MarketStatus {
  provider: string;
  marketOpen: boolean;
}

export type ConnectionState = 'connecting' | 'live' | 'offline';

/** One ranked stock from the backend screener. */
export interface ScreenerPick {
  rank: number;
  key: string;
  symbol: string;
  /** Company name from the index list, e.g. "Larsen & Toubro Ltd.". */
  name: string;
  /** Sector from the index list, e.g. "Capital Goods". */
  industry: string | null;
  price: number;
  /** % move today. */
  change1d: number;
  /** Entry + 2× the risk. */
  target: number;
  /** Just below the recent swing low. */
  stopLoss: number;
  /** Reward to risk at the scan price: 2 inside the buy zone, lower above it. */
  rewardToRisk: number;
  return1m: number;
  return6m: number;
  volatility: number;
  /** Worst fall over the horizon's look-back (1 month for weekly, 6 months for monthly), %. */
  maxDrawdown: number;
  rsi14: number;
  /** Weekly: % of past weeks with a 3%+ gain. Monthly: % of past months with a 5%+ gain. */
  hitRate: number;
  risk: 'Low' | 'Moderate';
  reasons: string[];
  /** Entry setup the stock shows right now; WAIT means none yet. */
  setup: SwingSetup;
  /** Buy zone: the price range to enter in. Stop and target are planned from its middle. */
  buyLow: number;
  buyHigh: number;
  /** True when the swing-low stop was too far away and was capped at the horizon's maximum. */
  stopCapped: boolean;
}

export type SwingSetup = 'BREAKOUT' | 'PULLBACK' | 'RSI_BOUNCE' | 'WAIT';

export type Horizon = 'WEEKLY' | 'MONTHLY';
export type Universe = 'NIFTY50' | 'MIDCAP_SELECT';

export interface ScreenerResult {
  universe: Universe;
  universeLabel: string;
  horizon: Horizon;
  status: 'running' | 'ready' | 'unavailable';
  computedAt: string | null;
  scanned: number;
  passed: number;
  picks: ScreenerPick[];
  criteria: string[];
}

/** Why a stock was flagged: a recent headline, or a sudden price move. */
export interface FlagReason {
  type: 'news' | 'price';
  text: string;
  source: string | null;
  url: string | null;
  publishedAt: string;
  /** -2 (strongly bad) to +2 (strongly good). */
  sentiment: number;
  /** The word or phrase that decided the sentiment. */
  term: string | null;
}

export interface StockFlag {
  key: string;
  level: 'GOOD' | 'BAD' | 'MIXED';
  score: number;
  summary: string;
  reasons: FlagReason[];
  checkedAt: string;
}

/** Every index and horizon, from one request. */
export interface ScreenerOverview {
  /** True while the backend is re-scanning. */
  scanning: boolean;
  results: Record<Universe, Record<Horizon, ScreenerResult>>;
}
