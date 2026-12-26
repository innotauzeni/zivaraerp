import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, switchMap, throwError } from 'rxjs';
import { SILENT, errorMessage } from './api.service';
import { AuthService } from './auth.service';
import { ToastService } from './toast.service';

const withToken = (req: HttpRequest<unknown>, token: string | null) =>
  token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

/** Adds the bearer token; on 401 refreshes once and retries; otherwise toasts the error. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  // Tells the API which school this is (the address in the browser), even behind proxies that rewrite the Host header.
  if (!/^https?:/i.test(req.url)) req = req.clone({ setHeaders: { 'X-Tenant-Host': location.host } });
  const auth = inject(AuthService);
  const toast = inject(ToastService);
  const router = inject(Router);
  const isAuthCall = req.url.includes('/auth/');

  return next(isAuthCall ? req : withToken(req, auth.accessToken())).pipe(
    catchError((err: HttpErrorResponse) => {
      if (err.status === 401 && auth.actingAs()) {
        toast.info('The sign-in-as session ended');
        auth.stopActingAs();
        return throwError(() => err);
      }
      if (err.status === 401 && !isAuthCall && auth.refreshToken()) {
        return auth.refresh().pipe(
          switchMap(token => next(withToken(req, token))),
          catchError(refreshErr => {
            auth.clear();
            toast.info('Your session expired, please sign in again');
            router.navigate(['/login'], { queryParams: { returnUrl: router.url } });
            return throwError(() => refreshErr);
          }),
        );
      }
      if (!req.context.get(SILENT) && !(err.status === 401 && !isAuthCall)) {
        toast.error(errorMessage(err));
      }
      return throwError(() => err);
    }),
  );
};
