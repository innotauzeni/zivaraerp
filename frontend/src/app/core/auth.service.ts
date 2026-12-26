import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, finalize, map, of, shareReplay, switchMap, tap, catchError } from 'rxjs';
import { API } from './api.service';
import { AuthResponse, Me } from './models';
import { storage } from './storage';

const ACCESS = 'access_token';
const REFRESH = 'refresh_token';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  private router = inject(Router);

  readonly me = signal<Me | null>(null);
  readonly user = computed(() => this.me()?.user ?? null);
  readonly isLoggedIn = computed(() => this.me() !== null);
  private readonly permissions = computed(() => new Set(this.me()?.permissions ?? []));

  private refreshing$: Observable<string> | null = null;

  accessToken() { return storage.get(ACCESS); }
  refreshToken() { return storage.get(REFRESH); }

  /** True when the user has any of the given permissions. */
  can(...perms: string[]): boolean {
    const mine = this.permissions();
    return perms.some(p => mine.has(p));
  }

  /** Called once at startup: restores the session if a token is stored. */
  restore(): Observable<unknown> {
    if (!this.accessToken() && !this.refreshToken()) return of(null);
    return this.loadMe().pipe(catchError(() => { this.clear(); return of(null); }));
  }

  login(email: string, password: string): Observable<Me> {
    return this.http.post<AuthResponse>(`${API}/auth/login`, { email, password }).pipe(
      tap(t => this.store(t)),
      switchMap(() => this.loadMe()),
    );
  }

  register(body: { fullName: string; email: string; password: string; accountType: 'STUDENT' | 'INSTRUCTOR' | 'PARENT' }): Observable<Me> {
    return this.http.post(`${API}/auth/register`, body).pipe(switchMap(() => this.login(body.email, body.password)));
  }

  loadMe(): Observable<Me> {
    return this.http.get<Me>(`${API}/users/me`).pipe(tap(me => this.me.set(me)));
  }

  /** Rotates the refresh token; concurrent callers share one request. */
  refresh(): Observable<string> {
    if (!this.refreshing$) {
      this.refreshing$ = this.http.post<AuthResponse>(`${API}/auth/refresh`, { refreshToken: this.refreshToken() }).pipe(
        tap(t => this.store(t)),
        map(t => t.accessToken),
        finalize(() => (this.refreshing$ = null)),
        shareReplay(1),
      );
    }
    return this.refreshing$;
  }

  logout() {
    const token = this.refreshToken();
    if (token) this.http.post(`${API}/auth/logout`, { refreshToken: token }).subscribe({ error: () => {} });
    this.clear();
    this.router.navigate(['/login']);
  }

  clear() {
    storage.set(ACCESS, null);
    storage.set(REFRESH, null);
    this.me.set(null);
  }

  private store(t: AuthResponse) {
    storage.set(ACCESS, t.accessToken);
    storage.set(REFRESH, t.refreshToken);
  }
}
