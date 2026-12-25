import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { BrandingService, contrastText, mix } from '../../core/branding.service';
import { ToastService } from '../../core/toast.service';
import { AdminSettings, EmailLogEntry, SettingsApi, SmtpSecurity } from '../../data/settings.api';
import { LogoComponent } from '../../shared/logo.component';
import { UI } from '../../shared/ui';

type Tab = 'branding' | 'email' | 'log';
const SMTP_PRESETS: { name: string; host: string; port: number; security: SmtpSecurity; hint: string }[] = [
  { name: 'Gmail / Google Workspace', host: 'smtp.gmail.com', port: 587, security: 'STARTTLS', hint: 'Use an App Password (Google Account → Security → App passwords).' },
  { name: 'Microsoft 365 / Outlook', host: 'smtp.office365.com', port: 587, security: 'STARTTLS', hint: 'SMTP AUTH must be enabled for the mailbox.' },
  { name: 'Zoho Mail', host: 'smtp.zoho.com', port: 465, security: 'SSL', hint: 'Use an app-specific password if 2FA is on.' },
  { name: 'Brevo (Sendinblue)', host: 'smtp-relay.brevo.com', port: 587, security: 'STARTTLS', hint: 'Username = your Brevo login, password = SMTP key.' },
  { name: 'Mailgun', host: 'smtp.mailgun.org', port: 587, security: 'STARTTLS', hint: 'Use the SMTP credentials of your sending domain.' },
  { name: 'cPanel / hosting mail', host: 'mail.yourdomain.co.zw', port: 465, security: 'SSL', hint: 'Use the full mailbox address as username.' },
];

/** Admin › Branding & email: white-label name/logo/colours/contacts, SMTP settings, test email and the email log. */
@Component({
  selector: 'app-branding-page',
  imports: [FormsModule, DatePipe, LogoComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Branding & email" subtitle="Make the platform your client's own, and set up the emails it sends." />

      <div class="tabs" style="margin-bottom:16px">
        <button class="tab" [class.active]="tab() === 'branding'" (click)="tab.set('branding')"><app-icon name="palette" [size]="16" /> Branding</button>
        <button class="tab" [class.active]="tab() === 'email'" (click)="tab.set('email')"><app-icon name="mail" [size]="16" /> Email (SMTP)</button>
        <button class="tab" [class.active]="tab() === 'log'" (click)="openLog()"><app-icon name="scroll-text" [size]="16" /> Email log</button>
      </div>

      @if (!loaded()) { <div class="skeleton" style="height:320px"></div> }
      @else {
        @if (tab() === 'branding') {
          <div class="split">
            <div class="card stack">
              <div class="field"><span class="label">Logo</span>
                <div class="row wrap" style="gap:12px">
                  <div class="logo-box">@if (logoUrl()) { <img [src]="logoUrl()" alt="Logo" /> } @else { <span class="faint small">No logo — the built-in mark is used</span> }</div>
                  <label class="btn btn-outline btn-sm"><app-icon name="upload" [size]="15" /> Upload<input type="file" accept="image/png,image/jpeg,image/webp" hidden (change)="upload($event)" /></label>
                  @if (logoUrl()) { <button class="btn btn-ghost btn-sm danger" type="button" (click)="removeLogo()"><app-icon name="trash-2" [size]="15" /> Remove</button> }
                </div>
                <span class="hint">PNG or JPG (shown on certificates too), WebP also works on the site. Max 2 MB; a wide logo about 400×120 px looks best.</span></div>
              <div class="grid-2">
                <div class="field"><label for="sn">Site name</label><input id="sn" class="input" [(ngModel)]="f.siteName" maxlength="100" /></div>
                <div class="field"><label for="tg">Tagline</label><input id="tg" class="input" [(ngModel)]="f.tagline" maxlength="150" placeholder="Learn. Grow. Know." /></div>
              </div>
              <div class="grid-2">
                <div class="field"><label for="pc">Main colour</label>
                  <div class="row" style="gap:8px"><input id="pc" type="color" class="swatch" [(ngModel)]="f.primaryColor" /><input class="input mono" [(ngModel)]="f.primaryColor" maxlength="7" /></div></div>
                <div class="field"><label for="ac">Accent colour</label>
                  <div class="row" style="gap:8px"><input id="ac" type="color" class="swatch" [(ngModel)]="f.accentColor" /><input class="input mono" [(ngModel)]="f.accentColor" maxlength="7" /></div></div>
              </div>
              <div class="row wrap" style="gap:6px">@for (p of palettes; track p.name) {
                <button type="button" class="pal" (click)="f.primaryColor = p.primary; f.accentColor = p.accent" [title]="p.name">
                  <span [style.background]="p.primary"></span><span [style.background]="p.accent"></span>{{ p.name }}</button> }</div>
              <div class="grid-2">
                <div class="field"><label for="se">Support email</label><input id="se" class="input" type="email" [(ngModel)]="f.supportEmail" placeholder="support@school.ac.zw" /></div>
                <div class="field"><label for="sp">Support phone</label><input id="sp" class="input" [(ngModel)]="f.supportPhone" placeholder="+263 77 123 4567" /></div>
              </div>
              <div class="field"><label for="ad">Address</label><input id="ad" class="input" [(ngModel)]="f.address" maxlength="300" placeholder="12 Samora Machel Ave, Harare" /></div>
              <div class="field"><label for="ft">Footer text</label><input id="ft" class="input" [(ngModel)]="f.footerText" maxlength="300" placeholder="© 2026 Masarakufa High School. All rights reserved." /></div>
              <div class="field"><label for="pu">Public website address</label><input id="pu" class="input mono" [(ngModel)]="f.publicUrl" placeholder="https://learn.school.ac.zw" />
                <span class="hint">Used in email links and certificate verification QR links. Leave empty to use the server default.</span></div>
              <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="button" (click)="save()" [disabled]="busy()"><app-icon name="check" [size]="16" /> Save branding</button></div>
            </div>

            <aside class="preview">
              <span class="faint small">Preview</span>
              <div class="pv-card">
                <div class="pv-head" [style.background]="heroPreview()">
                  @if (logoUrl()) { <img [src]="logoUrl()" alt="" class="pv-logo" /> } @else { <strong class="pv-name">{{ f.siteName || 'Your brand' }}</strong> }
                </div>
                <div class="pv-body">
                  <h3>{{ f.tagline || 'Learn anything, anywhere' }}</h3>
                  <p class="muted small">Buttons, links, badges and charts all follow your colours, in light and dark mode.</p>
                  <div class="row wrap" style="gap:8px">
                    <span class="pv-btn" [style.background]="f.primaryColor" [style.color]="btnText()">Enrol now</span>
                    <span class="pv-badge" [style.background]="soft()" [style.color]="f.primaryColor">Bestseller</span>
                    <span class="pv-link" [style.color]="f.accentColor">View course →</span>
                  </div>
                </div>
              </div>
              <span class="faint small">Sidebar</span>
              <div class="pv-side"><app-logo [size]="30" /></div>
            </aside>
          </div>
        }

        @if (tab() === 'email') {
          <div class="split">
            <div class="card stack">
              <label class="switch-row"><input type="checkbox" [(ngModel)]="f.mailEnabled" /> <strong>Send emails</strong>
                <span class="faint small">(password resets, welcome links, receipts, invitations, announcements…)</span></label>
              <div class="field"><span class="label">Quick setup</span>
                <div class="row wrap" style="gap:6px">@for (p of presets; track p.name) {
                  <button type="button" class="chip" (click)="usePreset(p)">{{ p.name }}</button> }</div>
                @if (presetHint()) { <span class="hint">{{ presetHint() }}</span> }</div>
              <div class="grid-3">
                <div class="field span2"><label for="sh">SMTP server</label><input id="sh" class="input mono" [(ngModel)]="f.smtpHost" placeholder="smtp.gmail.com" /></div>
                <div class="field"><label for="spt">Port</label><input id="spt" class="input" type="number" [(ngModel)]="f.smtpPort" placeholder="587" /></div>
              </div>
              <div class="grid-3">
                <div class="field"><label for="ss">Security</label><select id="ss" class="select" [(ngModel)]="f.smtpSecurity">
                  <option value="STARTTLS">STARTTLS (587)</option><option value="SSL">SSL/TLS (465)</option><option value="NONE">None (not recommended)</option></select></div>
                <div class="field"><label for="su">Username</label><input id="su" class="input" [(ngModel)]="f.smtpUsername" autocomplete="off" /></div>
                <div class="field"><label for="spw">Password</label><input id="spw" class="input" type="password" [(ngModel)]="smtpPassword" autocomplete="new-password"
                  [placeholder]="passwordSet() ? 'Saved — leave empty to keep' : 'App password'" /></div>
              </div>
              <div class="grid-2">
                <div class="field"><label for="fa">From address</label><input id="fa" class="input" type="email" [(ngModel)]="f.mailFromAddress" placeholder="no-reply@school.ac.zw" /></div>
                <div class="field"><label for="fn">From name</label><input id="fn" class="input" [(ngModel)]="f.mailFromName" [placeholder]="f.siteName" /></div>
              </div>
              <div class="field"><label for="tr">Test mode: send every email to</label>
                <input id="tr" class="input" type="email" [(ngModel)]="f.mailTestRecipient" placeholder="you@example.com — leave empty for normal delivery" />
                @if (f.mailTestRecipient) { <div class="warn">Test mode is on: real users will not receive emails; everything goes to {{ f.mailTestRecipient }}.</div> }
                @else { <span class="hint">Useful while testing with demo data so real people aren't emailed.</span> }</div>
              <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="button" (click)="save()" [disabled]="busy()"><app-icon name="check" [size]="16" /> Save email settings</button></div>
            </div>
            <aside class="card stack">
              <h3>Send a test email</h3>
              <p class="muted small">Save first, then send a sample branded email to check the SMTP settings.</p>
              <input class="input" type="email" [(ngModel)]="testTo" placeholder="you@example.com" />
              <button class="btn btn-outline" type="button" (click)="sendTest()" [disabled]="testing() || !testTo"><app-icon name="send" [size]="15" /> {{ testing() ? 'Sending…' : 'Send test email' }}</button>
              @if (testResult(); as r) {
                <div [class]="r.sent ? 'ok-box' : 'err-box'">{{ r.sent ? 'Sent to ' + r.deliveredTo + ' — check the inbox (and spam).' : r.error }}</div>
              }
            </aside>
          </div>
        }

        @if (tab() === 'log') {
          <div class="card pad-0">
            <div class="row toolbar">
              <div class="input-group grow"><app-icon class="icon-left" name="search" [size]="16" />
                <input class="input" placeholder="Search address or subject" [(ngModel)]="logQ" (keyup.enter)="loadLog(0)" /></div>
              <select class="select" style="width:150px" [(ngModel)]="logStatus" (ngModelChange)="loadLog(0)"><option value="">Any status</option><option>SENT</option><option>FAILED</option><option>SKIPPED</option></select>
              <button class="btn btn-outline" type="button" (click)="loadLog(logPage())"><app-icon name="refresh-cw" [size]="15" /></button>
            </div>
            <div class="table-wrap"><table class="table">
              <thead><tr><th>Status</th><th>To</th><th>Subject</th><th>Type</th><th>When</th></tr></thead>
              <tbody>
                @for (e of log(); track e.id) {
                  <tr>
                    <td><span class="badge" [class.success]="e.status === 'SENT'" [class.danger]="e.status === 'FAILED'">{{ e.status }}</span></td>
                    <td class="small">{{ e.toAddress }}@if (e.originalTo) { <br /><span class="faint">for {{ e.originalTo }}</span> }</td>
                    <td class="small">{{ e.subject }}@if (e.error) { <br /><span class="err small">{{ e.error }}</span> }</td>
                    <td class="small mono">{{ e.template }}</td>
                    <td class="small" [title]="e.createdAt | date: 'medium'">{{ e.createdAt | ago }}</td>
                  </tr>
                } @empty { <tr><td colspan="5"><app-empty icon="mail" title="No emails yet" text="Emails appear here once sending is switched on." /></td></tr> }
              </tbody>
            </table></div>
            <app-paginator [page]="logPage()" [size]="20" [total]="logTotal()" (pageChange)="loadLog($event)" />
          </div>
        }
      }
    </div>
  `,
  styles: [`
    .split { display: grid; grid-template-columns: minmax(0, 1fr) 360px; gap: 18px; align-items: start; }
    .grid-3 { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
    .span2 { grid-column: span 2; }
    .logo-box { min-width: 160px; height: 60px; border: 1px dashed var(--border); border-radius: var(--radius-sm); display: grid; place-items: center; padding: 6px 10px; background: var(--surface-2); }
    .logo-box img { max-height: 48px; max-width: 200px; object-fit: contain; }
    .swatch { width: 46px; height: 42px; padding: 2px; border: 1px solid var(--border); border-radius: 10px; background: var(--surface); cursor: pointer; }
    .pal { display: inline-flex; align-items: center; gap: 4px; padding: 5px 10px; border-radius: 999px; border: 1px solid var(--border); background: var(--surface); color: var(--text-muted); font-size: .78rem; cursor: pointer; }
    .pal span { width: 12px; height: 12px; border-radius: 50%; }
    .danger { color: var(--danger); }
    .preview { position: sticky; top: calc(var(--topbar-h) + 16px); display: flex; flex-direction: column; gap: 8px; }
    .pv-card { border-radius: var(--radius); overflow: hidden; border: 1px solid var(--border); background: var(--surface); }
    .pv-head { padding: 18px 20px; min-height: 64px; display: flex; align-items: center; }
    .pv-logo { max-height: 40px; max-width: 200px; background: rgba(255,255,255,.92); border-radius: 8px; padding: 4px 8px; }
    .pv-name { color: #fff; font-size: 1.2rem; }
    .pv-body { padding: 18px 20px; display: flex; flex-direction: column; gap: 10px; }
    .pv-body h3 { margin: 0; }
    .pv-btn { padding: 8px 16px; border-radius: 10px; font-weight: 700; font-size: .85rem; }
    .pv-badge { padding: 4px 10px; border-radius: 999px; font-weight: 600; font-size: .75rem; }
    .pv-link { font-weight: 600; font-size: .85rem; align-self: center; }
    .pv-side { padding: 14px 16px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface); }
    .switch-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .warn { margin-top: 6px; padding: 10px 12px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); font-size: .86rem; }
    .ok-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--success-soft); color: var(--success); font-size: .88rem; }
    .err-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .88rem; word-break: break-word; }
    .err { color: var(--danger); }
    .toolbar { padding: 14px 16px; gap: 10px; flex-wrap: wrap; border-bottom: 1px solid var(--border); }
    .toolbar .grow { flex: 1 1 240px; }
    @media (max-width: 1000px) { .split { grid-template-columns: 1fr; } .preview { position: static; } .grid-3 { grid-template-columns: 1fr; } .span2 { grid-column: auto; } }
  `],
})
export class BrandingPage {
  private api = inject(SettingsApi);
  private branding = inject(BrandingService);
  private toast = inject(ToastService);

  protected readonly presets = SMTP_PRESETS;
  protected readonly palettes = [
    { name: 'Zivara', primary: '#5b4cf0', accent: '#0ea5e9' }, { name: 'Ocean', primary: '#0369a1', accent: '#14b8a6' },
    { name: 'Forest', primary: '#15803d', accent: '#ca8a04' }, { name: 'Maroon', primary: '#9f1239', accent: '#f59e0b' },
    { name: 'Royal', primary: '#1e3a8a', accent: '#dc2626' }, { name: 'Sunset', primary: '#c2410c', accent: '#7c3aed' },
  ];
  protected readonly tab = signal<Tab>('branding');
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly logoUrl = signal<string | null>(null);
  protected readonly passwordSet = signal(false);
  protected readonly presetHint = signal<string | null>(null);
  protected readonly testing = signal(false);
  protected readonly testResult = signal<{ sent: boolean; error: string | null; deliveredTo: string } | null>(null);
  protected readonly log = signal<EmailLogEntry[]>([]);
  protected readonly logPage = signal(0);
  protected readonly logTotal = signal(0);
  protected logQ = '';
  protected logStatus = '';
  protected smtpPassword = '';
  protected testTo = '';
  protected f: any = {};
  private rev = signal(0);

  protected readonly heroPreview = computed(() => { this.rev(); return `linear-gradient(135deg, ${this.f.primaryColor ?? '#5b4cf0'}, ${this.f.accentColor ?? '#0ea5e9'})`; });
  protected readonly btnText = computed(() => { this.rev(); return contrastText(this.f.primaryColor ?? '#5b4cf0'); });
  protected readonly soft = computed(() => { this.rev(); return mix(this.f.primaryColor ?? '#5b4cf0', '#ffffff', 0.86); });

  constructor() {
    this.api.get().subscribe(s => { this.fill(s); this.loaded.set(true); });
    // keep the preview in sync while typing (form is a plain object)
    const timer = setInterval(() => this.rev.update(v => v + 1), 400);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  private fill(s: AdminSettings) {
    const b = s.branding;
    this.f = { siteName: b.siteName, tagline: b.tagline ?? '', primaryColor: b.primaryColor, accentColor: b.accentColor, supportEmail: b.supportEmail ?? '',
      supportPhone: b.supportPhone ?? '', address: b.address ?? '', footerText: b.footerText ?? '', publicUrl: b.publicUrl ?? '',
      mailEnabled: s.mailEnabled, smtpHost: s.smtpHost ?? '', smtpPort: s.smtpPort, smtpUsername: s.smtpUsername ?? '', smtpSecurity: s.smtpSecurity,
      mailFromAddress: s.mailFromAddress ?? '', mailFromName: s.mailFromName ?? '', mailTestRecipient: s.mailTestRecipient ?? '' };
    this.logoUrl.set(b.logoUrl);
    this.passwordSet.set(s.smtpPasswordSet);
    this.smtpPassword = '';
  }

  protected usePreset(p: (typeof SMTP_PRESETS)[number]) {
    this.f.smtpHost = p.host;
    this.f.smtpPort = p.port;
    this.f.smtpSecurity = p.security;
    this.presetHint.set(p.hint);
  }

  protected save() {
    const body = { ...this.f, smtpPort: this.f.smtpPort ? Number(this.f.smtpPort) : null, smtpPassword: this.smtpPassword ? this.smtpPassword : null };
    for (const k of ['tagline', 'supportEmail', 'supportPhone', 'address', 'footerText', 'publicUrl', 'smtpHost', 'smtpUsername', 'mailFromAddress', 'mailFromName', 'mailTestRecipient']) {
      if (body[k] === '') body[k] = null;
    }
    this.busy.set(true);
    this.api.save(body).subscribe({
      next: s => { this.busy.set(false); this.fill(s); this.branding.set(s.branding); this.toast.success('Saved — the whole site now uses these settings'); },
      error: () => this.busy.set(false),
    });
  }

  protected upload(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.api.uploadLogo(file).subscribe(b => { this.logoUrl.set(b.logoUrl); this.branding.set(b); this.toast.success('Logo updated'); });
  }

  protected removeLogo() {
    this.api.removeLogo().subscribe(b => { this.logoUrl.set(null); this.branding.set(b); this.toast.success('Logo removed'); });
  }

  protected sendTest() {
    this.testing.set(true);
    this.testResult.set(null);
    this.api.testEmail(this.testTo.trim()).subscribe({
      next: r => { this.testing.set(false); this.testResult.set(r); },
      error: () => this.testing.set(false),
    });
  }

  protected openLog() { this.tab.set('log'); this.loadLog(0); }

  protected loadLog(page: number) {
    this.api.log({ status: this.logStatus, q: this.logQ, page, size: 20 }).subscribe(p => { this.log.set(p.content); this.logTotal.set(p.totalElements); this.logPage.set(p.number); });
  }
}
