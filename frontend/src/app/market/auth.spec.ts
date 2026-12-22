import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthStore, PASSWORD_HEADER, authInterceptor } from './auth';

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let auth: AuthStore;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthStore);
  });

  afterEach(() => localStorage.clear());

  it('sends no header when no password is saved (local development)', () => {
    http.get('/api/status').subscribe();
    expect(backend.expectOne('/api/status').request.headers.has(PASSWORD_HEADER)).toBe(false);
  });

  it('sends the saved password on every request', () => {
    localStorage.setItem('stock-tracker.key', 'pw');
    http.get('/api/status').subscribe();
    expect(backend.expectOne('/api/status').request.headers.get(PASSWORD_HEADER)).toBe('pw');
  });

  it('locks the app on 401 and says whether a saved password was rejected', () => {
    http.get('/api/status').subscribe({ error: () => {} });
    backend.expectOne('/api/status').flush('', { status: 401, statusText: 'Unauthorized' });
    expect(auth.locked()).toBe(true);
    expect(auth.rejected()).toBe(false);

    localStorage.setItem('stock-tracker.key', 'wrong');
    http.get('/api/status').subscribe({ error: () => {} });
    backend.expectOne('/api/status').flush('', { status: 401, statusText: 'Unauthorized' });
    expect(auth.rejected()).toBe(true);
  });
});
