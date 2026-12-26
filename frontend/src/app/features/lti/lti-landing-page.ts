import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { UI } from '../../shared/ui';

/** Where an LMS launch (Moodle, Canvas…) lands: takes the tokens from the URL fragment and opens the course. */
@Component({
  selector: 'app-lti-landing-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      @if (error()) {
        <div class="card box">
          <app-icon name="circle-alert" [size]="28" />
          <h2>We couldn't sign you in</h2>
          <p class="muted">{{ error() }}</p>
          <a class="btn btn-primary" routerLink="/login">Sign in</a>
        </div>
      } @else {
        <div class="card box"><span class="spinner"></span><p class="muted">Opening your course…</p></div>
      }
    </div>
  `,
  styles: [`
    .wrap { min-height: 100vh; display: grid; place-items: center; padding: 24px; background: var(--bg); }
    .box { display: grid; justify-items: center; gap: 12px; padding: 32px; text-align: center; max-width: 420px; }
    .spinner { width: 34px; height: 34px; border: 3px solid var(--border); border-top-color: var(--primary); border-radius: 50%; animation: spin 0.8s linear infinite; }
    @keyframes spin { to { transform: rotate(360deg); } }
  `],
})
export class LtiLandingPage {
  private auth = inject(AuthService);
  private router = inject(Router);
  protected readonly error = signal<string | null>(null);

  constructor() {
    const p = new URLSearchParams(location.hash.slice(1));
    const access = p.get('access'), refresh = p.get('refresh');
    const next = p.get('next') ?? '/my-learning';
    history.replaceState(null, '', location.pathname); // keep tokens out of history
    if (!access || !refresh) { this.error.set('The launch from your learning platform was incomplete. Open the course again from there.'); return; }
    this.auth.adopt(access, refresh).subscribe({
      next: () => this.router.navigateByUrl(next.startsWith('/') && !next.startsWith('//') ? next : '/my-learning', { replaceUrl: true }),
      error: () => this.error.set('Your sign-in from the learning platform has expired. Open the course again from there.'),
    });
  }
}
