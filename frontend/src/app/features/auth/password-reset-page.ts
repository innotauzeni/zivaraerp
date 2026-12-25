import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { BrandingService } from '../../core/branding.service';
import { IconComponent } from '../../shared/icon.component';
import { LogoComponent } from '../../shared/logo.component';

/** "Forgot password" (send a link) and "Reset password" (choose a new one from the emailed link). */
@Component({
  selector: 'app-password-reset-page',
  imports: [FormsModule, RouterLink, IconComponent, LogoComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <div class="card box">
        <a routerLink="/" class="logo"><app-logo [size]="36" /></a>

        @if (mode === 'forgot') {
          @if (!sent()) {
            <h1>Forgot your password?</h1>
            <p class="muted">Enter the email you sign in with and we'll send you a link to choose a new password.</p>
            <form class="stack" (ngSubmit)="sendLink()" #f="ngForm">
              <div class="field"><label for="em">Email</label>
                <div class="input-group"><app-icon class="icon-left" name="mail" [size]="16" />
                  <input id="em" class="input" type="email" name="email" [(ngModel)]="email" required email autocomplete="email" /></div></div>
              <button class="btn btn-primary btn-lg btn-block" type="submit" [disabled]="busy() || f.invalid">{{ busy() ? 'Sending…' : 'Send reset link' }}</button>
            </form>
          } @else {
            <div class="done"><span class="ok"><app-icon name="mail-check" [size]="26" /></span>
              <h1>Check your email</h1>
              <p class="muted">If an account exists for <strong>{{ email }}</strong>, a reset link is on its way. It expires in 60 minutes.</p>
              <p class="faint small">No email after a few minutes? Check your spam folder, or contact {{ support() || 'the site administrator' }}.</p></div>
          }
          <p class="muted small back"><a routerLink="/login"><app-icon name="arrow-left" [size]="14" /> Back to sign in</a></p>
        } @else {
          @if (checking()) {
            <div class="skeleton" style="height:180px"></div>
          } @else if (!tokenOk()) {
            <div class="done"><span class="bad"><app-icon name="link-2-off" [size]="26" /></span>
              <h1>This link has expired</h1>
              <p class="muted">Reset links work once and only for a limited time. Ask for a new one.</p>
              <a class="btn btn-primary" routerLink="/forgot-password">Send a new link</a></div>
          } @else if (!changed()) {
            <h1>{{ purpose() === 'WELCOME' ? 'Set your password' : 'Choose a new password' }}</h1>
            <p class="muted">For {{ maskedEmail() }}. Use at least 8 characters.</p>
            <form class="stack" (ngSubmit)="reset()" #r="ngForm">
              <div class="field"><label for="p1">New password</label>
                <div class="input-group"><app-icon class="icon-left" name="lock" [size]="16" />
                  <input id="p1" class="input" [type]="show() ? 'text' : 'password'" name="p1" [(ngModel)]="password" required minlength="8" autocomplete="new-password" />
                  <button type="button" class="pw-toggle" (click)="show.set(!show())" [attr.aria-label]="show() ? 'Hide password' : 'Show password'">
                    <app-icon [name]="show() ? 'eye-off' : 'eye'" [size]="16" /></button></div></div>
              <div class="field"><label for="p2">Confirm password</label>
                <input id="p2" class="input" [type]="show() ? 'text' : 'password'" name="p2" [(ngModel)]="confirm" required autocomplete="new-password" />
                @if (confirm && confirm !== password) { <span class="err small">The passwords don't match.</span> }</div>
              @if (error()) { <div class="err-box">{{ error() }}</div> }
              <button class="btn btn-primary btn-lg btn-block" type="submit" [disabled]="busy() || r.invalid || confirm !== password">
                {{ busy() ? 'Saving…' : purpose() === 'WELCOME' ? 'Set password' : 'Change password' }}</button>
            </form>
          } @else {
            <div class="done"><span class="ok"><app-icon name="circle-check" [size]="26" /></span>
              <h1>Password saved</h1>
              <p class="muted">You can now sign in with your new password. For safety we signed you out on other devices.</p>
              <a class="btn btn-primary" routerLink="/login">Sign in</a></div>
          }
        }
      </div>
    </div>
  `,
  styles: [`
    .wrap { min-height: 100vh; display: grid; place-items: center; padding: 24px; background: var(--hero); }
    .box { width: min(440px, 100%); display: flex; flex-direction: column; gap: 14px; padding: 30px; animation: fade-up .3s var(--ease); }
    .logo { align-self: flex-start; margin-bottom: 6px; }
    .logo:hover { text-decoration: none; }
    h1 { margin: 0; font-size: 1.45rem; }
    p { margin: 0; line-height: 1.55; }
    .done { display: flex; flex-direction: column; align-items: flex-start; gap: 12px; }
    .ok, .bad { width: 52px; height: 52px; border-radius: 16px; display: grid; place-items: center; }
    .ok { background: var(--success-soft); color: var(--success); }
    .bad { background: var(--danger-soft); color: var(--danger); }
    .back { margin-top: 4px; }
    .back a { display: inline-flex; align-items: center; gap: 6px; }
    .pw-toggle { position: absolute; right: 8px; top: 50%; transform: translateY(-50%); border: 0; background: none; color: var(--text-muted); cursor: pointer; padding: 6px; }
    .input-group { position: relative; }
    .err { color: var(--danger); }
    .err-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .9rem; }
  `],
})
export class PasswordResetPage {
  private api = inject(ApiService);
  private branding = inject(BrandingService);
  protected readonly mode: 'forgot' | 'reset' = inject(ActivatedRoute).snapshot.data['mode'] ?? 'forgot';
  readonly token = input<string>();

  protected email = '';
  protected password = '';
  protected confirm = '';
  protected readonly busy = signal(false);
  protected readonly sent = signal(false);
  protected readonly checking = signal(true);
  protected readonly tokenOk = signal(false);
  protected readonly maskedEmail = signal('');
  protected readonly purpose = signal<'RESET' | 'WELCOME'>('RESET');
  protected readonly changed = signal(false);
  protected readonly show = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly support = computed(() => this.branding.branding().supportEmail);

  constructor() {
    if (this.mode === 'reset') {
      queueMicrotask(() => {
        const t = this.token();
        if (!t) { this.checking.set(false); return; }
        this.api.get<{ valid: boolean; email: string | null; purpose: 'RESET' | 'WELCOME' | null }>('/auth/reset-password/check', { token: t }, true).subscribe({
          next: r => { this.tokenOk.set(r.valid); this.maskedEmail.set(r.email ?? ''); this.purpose.set(r.purpose ?? 'RESET'); this.checking.set(false); },
          error: () => { this.tokenOk.set(false); this.checking.set(false); },
        });
      });
    }
  }

  protected sendLink() {
    this.busy.set(true);
    this.api.post('/auth/forgot-password', { email: this.email.trim() }).subscribe({
      next: () => { this.busy.set(false); this.sent.set(true); },
      error: () => this.busy.set(false),
    });
  }

  protected reset() {
    this.busy.set(true);
    this.error.set(null);
    this.api.post('/auth/reset-password', { token: this.token(), newPassword: this.password }, true).subscribe({
      next: () => { this.busy.set(false); this.changed.set(true); },
      error: e => { this.busy.set(false); this.error.set(e?.error?.message ?? 'This link is invalid or has expired. Request a new one.'); },
    });
  }
}
