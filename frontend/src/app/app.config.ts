import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling, withViewTransitions } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { routes } from './app.routes';
import { authInterceptor } from './core/http.interceptors';
import { AuthService } from './core/auth.service';
import { BrandingService } from './core/branding.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withInterceptors([authInterceptor])),
    provideRouter(routes, withComponentInputBinding(), withViewTransitions(),
      withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
    // restore the session (if any) before the first route guard runs
    provideAppInitializer(() => firstValueFrom(inject(AuthService).restore())),
    // white-label name, logo and colours
    provideAppInitializer(() => firstValueFrom(inject(BrandingService).load())),
  ],
};
