import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, finalize, map, of, shareReplay, switchMap, tap, catchError } from 'rxjs';
import { API } from './api.service';
import { AuthResponse, Me } from './models';
import { storage } from './storage';

const ACCESS = 'access_token';
const REFRESH = 'refresh_token';
const ACT = 'acting_as';
const ORIG_ACCESS = 'acting_orig_access';
const ORIG_REFRESH = 'acting_orig_refresh';

/** Set while a system owner is signed in as someone else. */
export interface ActingAs { name: string; email: string; by: string; external: boolean; }
function readActing(): ActingAs | null { try { return JSON.parse(storage.get(ACT) ?? 'null'); } catch { return null; } }

@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  private router = inject(Router);

  readonly me = signal<Me | null>(null);
  readonly user = computed(() => this.me()?.user ?? null);
  readonly isLoggedIn = computed(() => this.me() !== null);
  private readonly permissions = computed(() => new Set(this.me()?.permissions ?? []));
  readonly actingAs = signal<ActingAs | null>(readActing());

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

  /** Owner signs in as another user of this site; their own session is kept to return to. */
  startActingAs(token: string, who: { name: string; email: string }): Observable<Me> {
    if (!this.actingAs()) {
      storage.set(ORIG_ACCESS, this.accessToken());
      storage.set(ORIG_REFRESH, this.refreshToken());
    }
    const info: ActingAs = { name: who.name, email: who.email, by: this.user()?.fullName ?? 'system owner', external: false };
    storage.set(ACCESS, token);
    storage.set(REFRESH, null);
    storage.set(ACT, JSON.stringify(info));
    this.actingAs.set(info);
    return this.loadMe();
  }

  /** Opened from the platform in a school's own address (another browser origin): nothing to return to here. */
  startExternal(token: string, who: { name: string; email: string; by: string }): Observable<Me> {
    storage.set(ACCESS, token);
    storage.set(REFRESH, null);
    const info: ActingAs = { ...who, external: true };
    storage.set(ACT, JSON.stringify(info));
    this.actingAs.set(info);
    return this.loadMe();
  }

  stopActingAs() {
    const info = this.actingAs();
    storage.set(ACT, null);
    this.actingAs.set(null);
    if (!info || info.external) {
      this.clear();
      this.router.navigate(['/login']);
      return;
    }
    storage.set(ACCESS, storage.get(ORIG_ACCESS));
    storage.set(REFRESH, storage.get(ORIG_REFRESH));
    storage.set(ORIG_ACCESS, null);
    storage.set(ORIG_REFRESH, null);
    this.loadMe().subscribe({ next: () => this.router.navigateByUrl('/admin/users'), error: () => { this.clear(); this.router.navigate(['/login']); } });
  }

  clear() {
    storage.set(ACCESS, null);
    storage.set(REFRESH, null);
    this.me.set(null);
  }

  /** Signs in with tokens handed over by an LMS launch (LTI 1.3). */
  adopt(accessToken: string, refreshToken: string): Observable<Me> {
    storage.set(ACCESS, accessToken);
    storage.set(REFRESH, refreshToken);
    return this.loadMe();
  }

  private store(t: AuthResponse) {
    storage.set(ACCESS, t.accessToken);
    storage.set(REFRESH, t.refreshToken);
  }
}
