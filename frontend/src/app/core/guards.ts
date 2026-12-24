import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Signed in, and (if route data.permissions is set) holding at least one of them. */
export const authGuard: CanActivateFn = (route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.isLoggedIn()) {
    return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
  }
  const perms: string[] | undefined = route.data['permissions'];
  if (perms?.length && !auth.can(...perms)) {
    return router.createUrlTree(['/dashboard']);
  }
  return true;
};

/** Login/register pages: send signed-in users to their dashboard. */
export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isLoggedIn() ? inject(Router).createUrlTree(['/dashboard']) : true;
};
