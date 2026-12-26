import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';

/** Landing page when the platform owner opens a school "signed in as" one of its users (token passed in the URL fragment). */
@Component({
  selector: 'app-acting-as-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="page" style="display:grid;place-items:center;min-height:60vh"><p class="muted">{{ message() }}</p></div>`,
})
export class ActingAsPage {
  protected readonly message = signal('Signing in…');

  constructor() {
    const auth = inject(AuthService), router = inject(Router);
    const params = new URLSearchParams(location.hash.replace(/^#/, ''));
    history.replaceState(null, '', location.pathname);      // keep the token out of history
    const token = params.get('token');
    let who = { name: 'user', email: '', by: 'the platform owner' };
    try { who = { ...who, ...JSON.parse(params.get('who') ?? '{}') }; } catch { /* ignore */ }
    if (!token) { this.message.set('This link is not valid.'); return; }
    auth.startExternal(token, who).subscribe({
      next: () => router.navigateByUrl('/dashboard', { replaceUrl: true }),
      error: () => { this.message.set('The link has expired. Start again from the platform.'); auth.stopActingAs(); },
    });
  }
}
