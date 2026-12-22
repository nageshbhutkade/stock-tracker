import { HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { tap } from 'rxjs';

const STORAGE_KEY = 'stock-tracker.key';
export const PASSWORD_HEADER = 'X-App-Key';

/**
 * The app password for a deployed backend, kept in this browser's local storage. Locally the
 * backend has no password and none of this is used.
 */
@Injectable({ providedIn: 'root' })
export class AuthStore {
  /** True once the backend has answered "password required". */
  readonly locked = signal(false);
  /** True when the password we sent was wrong (so the unlock screen can say so). */
  readonly rejected = signal(false);

  key(): string | null {
    try {
      return localStorage.getItem(STORAGE_KEY);
    } catch {
      return null;
    }
  }

  /** Save the password and reload, so every request and the live connection start fresh with it. */
  unlock(password: string): void {
    localStorage.setItem(STORAGE_KEY, password);
    location.reload();
  }

  lock(): void {
    localStorage.removeItem(STORAGE_KEY);
    location.reload();
  }

  /** Called on a 401 from the backend. */
  required(): void {
    this.rejected.set(this.key() != null);
    this.locked.set(true);
  }
}

/** Adds the password to API calls and shows the unlock screen when the backend asks for one. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthStore);
  const key = auth.key();
  const request = key ? req.clone({ setHeaders: { [PASSWORD_HEADER]: key } }) : req;
  return next(request).pipe(
    tap({
      error: (e: { status?: number }) => {
        if (e?.status === 401) auth.required();
      },
    }),
  );
};
