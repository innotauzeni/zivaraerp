import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ThemeService } from '../../core/theme.service';
import { IconComponent } from '../../shared/icon.component';
import { environment } from '../../../environments/environment';
import { LogoComponent } from '../../shared/logo.component';
import { BrandingService } from '../../core/branding.service';

/** Sign in and sign up share one page (route data.mode). */
@Component({
  selector: 'app-auth-page',
  imports: [FormsModule, RouterLink, IconComponent, LogoComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="auth">
      <section class="hero">
        <a class="brand" routerLink="/"><app-logo [size]="38" tone="light" /></a>
        <div class="hero-copy">
          <h1>Learn anything.<br />Teach everyone.</h1>
          <p>Video courses from real instructors, progress tracking that keeps you going, and simple payments with EcoCash, OneMoney and cards.</p>
          <ul class="perks">
            <li><app-icon name="play-circle" /> Learn at your own pace</li>
            <li><app-icon name="trophy" /> Track every lesson you finish</li>
            <li><app-icon name="wallet" /> Instructors earn on every sale</li>
          </ul>
        </div>
        <div class="blob b1"></div><div class="blob b2"></div>
      </section>

      <section class="panel">
        <button class="btn btn-ghost btn-icon theme" type="button" (click)="theme.cycle()" aria-label="Toggle theme">
          <app-icon [name]="theme.isDark() ? 'moon' : 'sun'" />
        </button>
        <form class="form" (ngSubmit)="submit()" #f="ngForm">
          <div>
            <h2>{{ isLogin() ? 'Welcome back' : 'Create your account' }}</h2>
            <p class="muted">{{ isLogin() ? 'Sign in to continue learning.' : 'Join as a learner or start teaching.' }}</p>
          </div>

          @if (!isLogin()) {
            <div class="tabs role-tabs">
              <button type="button" class="tab" [class.active]="model.accountType === 'STUDENT'" (click)="model.accountType = 'STUDENT'">
                <app-icon name="book-open" [size]="16" /> I want to learn
              </button>
              <button type="button" class="tab" [class.active]="model.accountType === 'INSTRUCTOR'" (click)="model.accountType = 'INSTRUCTOR'">
                <app-icon name="presentation" [size]="16" /> I want to teach
              </button>
              <button type="button" class="tab" [class.active]="model.accountType === 'PARENT'" (click)="model.accountType = 'PARENT'">
                <app-icon name="users" [size]="16" /> I'm a parent
              </button>
            </div>
            <div class="field">
              <label for="name">Full name</label>
              <input id="name" class="input" name="fullName" [(ngModel)]="model.fullName" required maxlength="100" autocomplete="name" />
            </div>
          }
          <div class="field">
            <label for="email">Email</label>
            <div class="input-group">
              <app-icon class="icon-left" name="mail" [size]="16" />
              <input id="email" class="input" type="email" name="email" [(ngModel)]="model.email" required email autocomplete="email" />
            </div>
          </div>
          <div class="field">
            <label for="pw">Password</label>
            <div class="input-group">
              <app-icon class="icon-left" name="lock" [size]="16" />
              <input id="pw" class="input" [type]="showPw() ? 'text' : 'password'" name="password" [(ngModel)]="model.password"
                     required [minlength]="isLogin() ? 1 : 8" [autocomplete]="isLogin() ? 'current-password' : 'new-password'" />
              <button type="button" class="pw-toggle" (click)="showPw.set(!showPw())" [attr.aria-label]="showPw() ? 'Hide password' : 'Show password'">
                <app-icon [name]="showPw() ? 'eye-off' : 'eye'" [size]="16" />
              </button>
            </div>
            @if (!isLogin()) { <span class="hint">At least 8 characters.</span> }
            @if (isLogin()) { <a class="forgot small" routerLink="/forgot-password">Forgot password?</a> }
          </div>

          <button class="btn btn-primary btn-lg btn-block" type="submit" [disabled]="busy() || f.invalid">
            {{ busy() ? 'Please wait…' : isLogin() ? 'Sign in' : 'Create account' }}
          </button>

          <p class="muted small switch">
            @if (isLogin()) { New here? <a routerLink="/register">Create an account</a> }
            @else { Already have an account? <a routerLink="/login">Sign in</a> }
          </p>
        </form>
      </section>
    </div>
  `,
  styles: [`
    .forgot { align-self: flex-end; margin-top: 2px; }
    .auth { min-height: 100vh; display: grid; grid-template-columns: 1.1fr 1fr; }
    .hero { position: relative; overflow: hidden; padding: 40px 56px; color: #fff; background: var(--hero); display: flex; flex-direction: column; }
    .brand { display: flex; align-items: center; gap: 10px; color: #fff; font-weight: 800; font-size: 1.15rem; z-index: 1; }
    .brand:hover { text-decoration: none; }
    .mark { width: 40px; height: 40px; border-radius: 12px; display: grid; place-items: center; background: rgba(255,255,255,.18); }
    .hero-copy { margin: auto 0; max-width: 480px; z-index: 1; display: flex; flex-direction: column; gap: 18px; }
    .hero-copy h1 { font-size: 2.7rem; font-weight: 800; letter-spacing: -.03em; }
    .hero-copy p { opacity: .9; font-size: 1.05rem; }
    .perks { list-style: none; padding: 0; margin: 8px 0 0; display: flex; flex-direction: column; gap: 12px; }
    .perks li { display: flex; align-items: center; gap: 10px; font-weight: 500; }
    .blob { position: absolute; border-radius: 50%; filter: blur(10px); opacity: .35; background: #fff; }
    .b1 { width: 340px; height: 340px; right: -120px; top: -80px; opacity: .14; }
    .b2 { width: 260px; height: 260px; left: -90px; bottom: -90px; opacity: .12; }
    .panel { position: relative; display: grid; place-items: center; padding: 32px 20px; background: var(--bg); }
    .theme { position: absolute; top: 18px; right: 18px; }
    .form { width: 100%; max-width: 400px; display: flex; flex-direction: column; gap: 18px; animation: fade-up .4s var(--ease); }
    .form h2 { font-size: 1.6rem; margin-bottom: 4px; }
    .role-tabs { width: 100%; }
    .role-tabs .tab { flex: 1; justify-content: center; }
    .pw-toggle { position: absolute; right: 8px; top: 50%; transform: translateY(-50%); border: 0; background: transparent; color: var(--text-faint); cursor: pointer; padding: 6px; }
    .switch { text-align: center; }
    @media (max-width: 900px) { .auth { grid-template-columns: 1fr; } .hero { display: none; } }
  `],
})
export class AuthPage {
  protected auth = inject(AuthService);
  protected theme = inject(ThemeService);
  private router = inject(Router);
  private route = inject(ActivatedRoute);

  readonly mode = input<'login' | 'register'>('login');
  protected readonly isLogin = computed(() => this.mode() === 'login');
  protected readonly brand = inject(BrandingService).name;
  protected readonly busy = signal(false);
  protected readonly showPw = signal(false);
  protected model = { fullName: '', email: '', password: '', accountType: 'STUDENT' as 'STUDENT' | 'INSTRUCTOR' | 'PARENT' };

  protected submit() {
    this.busy.set(true);
    const done$ = this.isLogin()
      ? this.auth.login(this.model.email.trim(), this.model.password)
      : this.auth.register({ ...this.model, email: this.model.email.trim() });
    done$.subscribe({
      next: () => {
        const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl');
        const parentOnly = this.auth.can('children.view') && !this.auth.can('learning.view');
        this.router.navigateByUrl(returnUrl || (parentOnly ? '/parent/children' : '/dashboard'));
      },
      error: () => this.busy.set(false),
    });
  }
}
