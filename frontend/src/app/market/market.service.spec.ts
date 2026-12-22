import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MarketService } from './market.service';
import { Quote } from './market.models';

const quote = (key: string, lastPrice: number): Quote => ({
  key,
  exchange: 'NSE',
  symbol: key.split(':')[1],
  lastPrice,
  change: 1,
  changePercent: 0.5,
  open: null,
  high: null,
  low: null,
  previousClose: null,
  volume: null,
  week52High: null,
  week52Low: null,
  timestamp: new Date().toISOString(),
  source: 'mock',
});

describe('MarketService', () => {
  let service: MarketService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(MarketService);
    http = TestBed.inject(HttpTestingController);
  });

  it('merges ticks into the quotes signal and notifies listeners', () => {
    const seen: string[] = [];
    service.onTicks((qs) => qs.forEach((q) => seen.push(q.key)));
    service.applyTicks([quote('NSE:TCS', 100), quote('NSE:INFY', 50)]);
    service.applyTicks([quote('NSE:TCS', 101)]);

    expect(service.quotes()['NSE:TCS'].lastPrice).toBe(101);
    expect(service.quotes()['NSE:INFY'].lastPrice).toBe(50);
    expect(seen).toEqual(['NSE:TCS', 'NSE:INFY', 'NSE:TCS']);
  });

  it('posts a new watchlist entry', () => {
    service.add('BSE', 'SBIN').subscribe();
    const req = http.expectOne((r) => r.url.endsWith('/api/watchlist'));
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ exchange: 'BSE', symbol: 'SBIN' });
  });
});
