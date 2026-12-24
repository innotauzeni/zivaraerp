import { HttpClient, HttpContext, HttpContextToken, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** All API calls go through /api (proxied to Spring Boot in dev, reverse-proxied in prod). */
export const API = '/api';

/** Set on a request to stop the global error toast (the caller handles the error itself). */
export const SILENT = new HttpContextToken<boolean>(() => false);

type Params = Record<string, string | number | boolean | null | undefined>;

@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);

  get<T>(path: string, params?: Params, silent = false): Observable<T> {
    return this.http.get<T>(API + path, { params: toParams(params), context: ctx(silent) });
  }

  post<T>(path: string, body: unknown = {}, silent = false): Observable<T> {
    return this.http.post<T>(API + path, body, { context: ctx(silent) });
  }

  put<T>(path: string, body: unknown = {}, silent = false): Observable<T> {
    return this.http.put<T>(API + path, body, { context: ctx(silent) });
  }

  delete<T = void>(path: string): Observable<T> {
    return this.http.delete<T>(API + path);
  }

  /** Authenticated file download (the interceptor adds the token), saved with the given name. */
  download(path: string, fileName: string): void {
    this.http.get(API + path, { responseType: 'blob' }).subscribe(blob => {
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = fileName;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    });
  }

  upload<T>(path: string, file: File, extra?: Params): Observable<T> {
    const form = new FormData();
    form.append('file', file);
    return this.http.post<T>(API + path, form, { params: toParams(extra) });
  }
}

function ctx(silent: boolean): HttpContext {
  return new HttpContext().set(SILENT, silent);
}

function toParams(params?: Params): HttpParams {
  let p = new HttpParams();
  for (const [k, v] of Object.entries(params ?? {})) {
    if (v !== null && v !== undefined && v !== '') p = p.set(k, String(v));
  }
  return p;
}

/** Best human-readable message from an API error (ApiErrorResponse, plain string, or network). */
export function errorMessage(err: any): string {
  const body = err?.error;
  if (body?.validationErrors && Object.keys(body.validationErrors).length) {
    return Object.entries(body.validationErrors).map(([f, m]) => `${f}: ${m}`).join(' · ');
  }
  if (body?.message) return body.message;
  if (typeof body === 'string' && body.length < 300) return body;
  if (err?.status === 0) return 'Cannot reach the server';
  return err?.message ?? 'Something went wrong';
}
