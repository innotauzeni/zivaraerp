import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ToastService } from '../../core/toast.service';
import { AuthService } from '../../core/auth.service';
import { CreatedSchool, PlatformApi, School, SchoolsOverview } from '../../data/platform.api';
import { UI } from '../../shared/ui';

interface SchoolForm {
  name: string; code: string; domains: string; publicUrl: string; maxUsers: number | null; maxCourses: number | null;
  adminName: string; adminEmail: string; adminPassword: string; contactName: string; contactEmail: string; notes: string;
}
const emptyForm = (): SchoolForm => ({ name: '', code: '', domains: '', publicUrl: '', maxUsers: null, maxCourses: null,
  adminName: '', adminEmail: '', adminPassword: '', contactName: '', contactEmail: '', notes: '' });

/** Platform › Schools: every school or company running on this installation, each with its own database and address. */
@Component({
  selector: 'app-schools-page',
  imports: [FormsModule, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Platform" title="Schools" subtitle="Each school or company gets its own site, branding, users, courses, payments and storage — all from this one installation.">
        <button class="btn btn-primary" type="button" (click)="openCreate()"><app-icon name="plus" [size]="16" /> Add school</button>
      </app-page-header>

      @if (data(); as d) {
        <div class="grid-4 stats">
          <app-stat-card label="Schools" [value]="d.schools.length" icon="school" />
          <app-stat-card label="Active" [value]="count('ACTIVE')" icon="circle-check" />
          <app-stat-card label="Suspended" [value]="count('SUSPENDED')" icon="pause" />
          <app-stat-card label="Students & staff" [value]="totalUsers()" icon="users" />
        </div>

        <div class="card hint">
          <app-icon name="info" [size]="18" />
          <div>A school opens at <strong>its-code.{{ d.baseDomains[0] || 'localhost' }}</strong>{{ d.baseDomains[0] === 'localhost' ? ' (for example http://demo.localhost:8095 — works on this computer without any DNS setup)' : '' }},
            or at its own domain (e.g. <em>learn.school.ac.zw</em>) once that domain points to this server. This page — the platform — stays at the main address.</div>
        </div>

        @if (!d.schools.length) {
          <app-empty icon="school" title="No schools yet" text="Add your first client: they get their own site, admin account and database in a few seconds." />
        } @else {
          <div class="schools">
            @for (s of d.schools; track s.id) {
              <article class="card school">
                <div class="top">
                  <div class="avatar">{{ s.name.charAt(0) }}</div>
                  <div class="who">
                    <h3>{{ s.name }}</h3>
                    <a [href]="s.address" target="_blank" rel="noopener" class="small">{{ s.address }} <app-icon name="external-link" [size]="12" /></a>
                  </div>
                  <span class="badge" [class.success]="s.status === 'ACTIVE'" [class.warning]="s.status === 'SUSPENDED' || s.status === 'PROVISIONING'" [class.danger]="s.status === 'FAILED'">{{ label(s.status) }}</span>
                </div>
                @if (s.status === 'FAILED' && s.lastError) { <div class="err small">{{ s.lastError }}</div> }
                <div class="nums">
                  <div><strong>{{ s.stats['users'] ?? '–' }}</strong><span>users{{ s.maxUsers != null ? ' / ' + s.maxUsers : '' }}</span></div>
                  <div><strong>{{ s.stats['courses'] ?? '–' }}</strong><span>courses{{ s.maxCourses != null ? ' / ' + s.maxCourses : '' }}</span></div>
                  <div><strong>{{ s.stats['enrollments'] ?? '–' }}</strong><span>enrollments</span></div>
                </div>
                <dl class="meta small">
                  <dt>Code</dt><dd><code>{{ s.code }}</code></dd>
                  @if (s.domains.length) { <dt>Domains</dt><dd>{{ s.domains.join(', ') }}</dd> }
                  <dt>Storage</dt><dd>{{ s.storage || 'Platform storage' }}</dd>
                  @if (s.contactName || s.contactEmail) { <dt>Contact</dt><dd>{{ s.contactName }} {{ s.contactEmail ? '· ' + s.contactEmail : '' }}</dd> }
                  <dt>Created</dt><dd>{{ s.createdAt | date: 'mediumDate' }}</dd>
                </dl>
                <div class="actions">
                  <a class="btn btn-outline btn-sm" [href]="s.address + '/login'" target="_blank" rel="noopener"><app-icon name="external-link" [size]="14" /> Open</a>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="openEdit(s)"><app-icon name="pencil" [size]="14" /> Edit</button>
                  @if (s.status === 'ACTIVE' && canImpersonate) { <button class="btn btn-ghost btn-sm" type="button" (click)="signInAs(s)"><app-icon name="log-in" [size]="14" /> Sign in as admin</button> }
                  @if (s.status === 'ACTIVE') { <button class="btn btn-ghost btn-sm" type="button" (click)="suspend(s)"><app-icon name="pause" [size]="14" /> Suspend</button> }
                  @if (s.status === 'SUSPENDED') { <button class="btn btn-ghost btn-sm" type="button" (click)="activate(s)"><app-icon name="play" [size]="14" /> Activate</button> }
                  @if (s.status === 'SUSPENDED' || s.status === 'FAILED') { <button class="btn btn-ghost btn-sm danger-text" type="button" (click)="deleting.set(s); confirmCode = ''"><app-icon name="trash-2" [size]="14" /> Delete</button> }
                </div>
              </article>
            }
          </div>
        }
      } @else { <div class="skeleton" style="height:300px"></div> }
    </div>

    <app-modal [title]="editing() ? 'Edit ' + editing()!.name : 'Add a school'" [open]="formOpen()" (closed)="formOpen.set(false)" [width]="640">
      @if (formOpen()) {
        <div class="stack">
          <div class="grid-2">
            <div class="field"><label for="n">School or company name</label><input id="n" class="input" [(ngModel)]="f.name" (ngModelChange)="autoCode()" maxlength="150" placeholder="e.g. Hillside Academy" /></div>
            <div class="field"><label for="cd">Code (web address)</label>
              <input id="cd" class="input" [(ngModel)]="f.code" [disabled]="!!editing()" (ngModelChange)="codeTouched = true" maxlength="30" placeholder="hillside" />
              <span class="faint small">{{ f.code || 'code' }}.{{ data()?.baseDomains?.[0] || 'localhost' }} · lowercase letters, digits, dashes{{ editing() ? ' · cannot be changed' : '' }}</span></div>
          </div>
          <div class="field"><label for="dm">Own domains <span class="faint">(optional, comma-separated)</span></label>
            <input id="dm" class="input" [(ngModel)]="f.domains" placeholder="learn.hillside.ac.zw" />
            <span class="faint small">Point the domain's DNS (A or CNAME record) to this server, and add it to the IIS site's bindings.</span></div>
          <div class="field"><label for="pu">Public web address <span class="faint">(optional — used in emails, certificates and payment returns)</span></label>
            <input id="pu" class="input" [(ngModel)]="f.publicUrl" placeholder="https://learn.hillside.ac.zw" /></div>
          <div class="grid-2">
            <div class="field"><label for="mu">User limit <span class="faint">(empty = unlimited)</span></label><input id="mu" class="input" type="number" min="0" [(ngModel)]="f.maxUsers" /></div>
            <div class="field"><label for="mc">Course limit <span class="faint">(empty = unlimited)</span></label><input id="mc" class="input" type="number" min="0" [(ngModel)]="f.maxCourses" /></div>
          </div>
          @if (!editing()) {
            <h4 class="sub">School administrator</h4>
            <div class="grid-2">
              <div class="field"><label for="an">Full name</label><input id="an" class="input" [(ngModel)]="f.adminName" maxlength="100" /></div>
              <div class="field"><label for="ae">Email</label><input id="ae" class="input" type="email" [(ngModel)]="f.adminEmail" maxlength="150" /></div>
            </div>
            <div class="field"><label for="ap">Password <span class="faint">(optional — leave empty to generate one)</span></label>
              <input id="ap" class="input" type="text" [(ngModel)]="f.adminPassword" minlength="8" maxlength="72" autocomplete="new-password" /></div>
          } @else {
            <div class="grid-2">
              <div class="field"><label for="cn">Contact name</label><input id="cn" class="input" [(ngModel)]="f.contactName" maxlength="150" /></div>
              <div class="field"><label for="ce">Contact email</label><input id="ce" class="input" type="email" [(ngModel)]="f.contactEmail" maxlength="150" /></div>
            </div>
          }
          <div class="field"><label for="no">Notes <span class="faint">(plan, billing, anything)</span></label><textarea id="no" class="textarea" rows="2" [(ngModel)]="f.notes" maxlength="1000"></textarea></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="formOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="save()" [disabled]="saving() || !valid()">
              {{ saving() ? (editing() ? 'Saving…' : 'Setting up the school…') : (editing() ? 'Save' : 'Create school') }}</button>
          </div>
          @if (saving() && !editing()) { <span class="faint small">Creating the database and its tables — this takes a few seconds.</span> }
        </div>
      }
    </app-modal>

    <app-modal title="School ready" [open]="!!created()" (closed)="created.set(null)" [width]="520">
      @if (created(); as c) {
        <div class="stack">
          <p><strong>{{ c.school.name }}</strong> is set up. Send these sign-in details to the school's administrator:</p>
          <div class="creds">
            <div><span>Address</span><a [href]="c.school.address + '/login'" target="_blank" rel="noopener">{{ c.school.address }}/login</a></div>
            <div><span>Email</span><code>{{ c.adminEmail }}</code></div>
            <div><span>Password</span><code>{{ c.temporaryPassword || '(the password you typed)' }}</code></div>
          </div>
          @if (c.temporaryPassword) { <p class="warn small">This password is shown only once. Ask them to change it under My profile after signing in.</p> }
          <p class="muted small">Next, they set their name, logo and colours (Branding & email), payment gateways and, if they want, their own cloud storage.</p>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-outline" type="button" (click)="copyCreds(c)"><app-icon name="copy" [size]="15" /> Copy details</button>
            <button class="btn btn-primary" type="button" (click)="created.set(null)">Done</button></div>
        </div>
      }
    </app-modal>

    <app-modal title="Delete school" [open]="!!deleting()" (closed)="deleting.set(null)" [width]="480">
      @if (deleting(); as s) {
        <div class="stack">
          <p>This permanently deletes <strong>{{ s.name }}</strong> and its database: every user, course, enrollment, order and setting. Files in storage are kept.</p>
          <div class="field"><label for="cc">Type <code>{{ s.code }}</code> to confirm</label><input id="cc" class="input" [(ngModel)]="confirmCode" autocomplete="off" /></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="deleting.set(null)">Cancel</button>
            <button class="btn btn-danger" type="button" (click)="remove(s)" [disabled]="confirmCode !== s.code || saving()">Delete forever</button></div>
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .stats { margin: 18px 0 14px; }
    .hint { display: flex; gap: 12px; align-items: flex-start; padding: 14px 16px; margin-bottom: 18px; background: var(--primary-soft); border-color: transparent; font-size: .9rem; }
    .schools { display: grid; grid-template-columns: repeat(auto-fill, minmax(330px, 1fr)); gap: 16px; }
    .school { display: flex; flex-direction: column; gap: 14px; }
    .top { display: flex; align-items: center; gap: 12px; }
    .avatar { width: 44px; height: 44px; border-radius: 12px; display: grid; place-items: center; font-weight: 800; font-size: 1.2rem;
      background: var(--primary); color: var(--primary-text, #fff); flex-shrink: 0; }
    .who { flex: 1; min-width: 0; }
    .who h3 { margin: 0; font-size: 1.02rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .who a { color: var(--text-muted); display: inline-flex; gap: 4px; align-items: center; word-break: break-all; }
    .nums { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
    .nums div { background: var(--surface-2); border-radius: var(--radius-sm); padding: 8px 10px; display: flex; flex-direction: column; }
    .nums strong { font-size: 1.15rem; }
    .nums span { font-size: .72rem; color: var(--text-muted); }
    .meta { display: grid; grid-template-columns: auto 1fr; gap: 4px 12px; margin: 0; }
    .meta dt { color: var(--text-muted); }
    .meta dd { margin: 0; min-width: 0; overflow-wrap: anywhere; }
    .actions { display: flex; flex-wrap: wrap; gap: 6px; margin-top: auto; }
    .danger-text { color: var(--danger); }
    .err { padding: 8px 10px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); }
    .warn { padding: 8px 10px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); margin: 0; }
    .sub { margin: 6px 0 0; }
    .creds { display: flex; flex-direction: column; gap: 8px; padding: 12px 14px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .creds div { display: grid; grid-template-columns: 80px 1fr; gap: 10px; align-items: center; }
    .creds span { color: var(--text-muted); font-size: .85rem; }
    .creds code, .creds a { overflow-wrap: anywhere; }
  `],
})
export class SchoolsPage {
  private api = inject(PlatformApi);
  private toast = inject(ToastService);
  protected readonly data = signal<SchoolsOverview | null>(null);
  protected readonly formOpen = signal(false);
  protected readonly editing = signal<School | null>(null);
  protected readonly created = signal<CreatedSchool | null>(null);
  protected readonly deleting = signal<School | null>(null);
  protected readonly saving = signal(false);
  protected readonly totalUsers = computed(() => (this.data()?.schools ?? []).reduce((n, s) => n + (s.stats['users'] ?? 0), 0));
  protected f: SchoolForm = emptyForm();
  protected codeTouched = false;
  protected confirmCode = '';

  constructor() { this.load(); }

  private load() { this.api.schools().subscribe(d => this.data.set(d)); }

  protected readonly canImpersonate = inject(AuthService).can('users.impersonate');

  protected signInAs(s: School) {
    const email = prompt(`Sign in to ${s.name} as which user?\nLeave empty for the school's administrator. This is logged.`, '');
    if (email === null) return;
    this.api.impersonateInSchool(s.id, email.trim()).subscribe(r => {
      const who = encodeURIComponent(JSON.stringify({ name: r.fullName, email: r.email, by: 'the platform owner' }));
      window.open(`${r.schoolAddress}/acting-as#token=${encodeURIComponent(r.accessToken)}&who=${who}`, '_blank', 'noopener');
    });
  }

  protected count(status: string) { return (this.data()?.schools ?? []).filter(s => s.status === status).length; }
  protected label(s: string) { return ({ ACTIVE: 'Active', SUSPENDED: 'Suspended', PROVISIONING: 'Setting up', FAILED: 'Setup failed' } as Record<string, string>)[s] ?? s; }

  protected openCreate() { this.editing.set(null); this.f = emptyForm(); this.codeTouched = false; this.formOpen.set(true); }
  protected openEdit(s: School) {
    this.editing.set(s);
    this.f = { ...emptyForm(), name: s.name, code: s.code, domains: s.domains.join(', '), publicUrl: s.publicUrl ?? '', maxUsers: s.maxUsers, maxCourses: s.maxCourses,
      contactName: s.contactName ?? '', contactEmail: s.contactEmail ?? '', notes: s.notes ?? '' };
    this.formOpen.set(true);
  }

  protected autoCode() {
    if (this.editing() || this.codeTouched) return;
    const words = this.f.name.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^a-z0-9\s-]/g, '').trim().split(/\s+/)
      .filter(w => w && !['the', 'of', 'and', 'school', 'high', 'college', 'academy', 'ltd', 'pvt'].includes(w));
    let code = (words[0] ?? '').replace(/^[^a-z]+/, '').slice(0, 30);
    if (code.length < 2) code = this.f.name.toLowerCase().replace(/[^a-z0-9]/g, '').replace(/^[^a-z]+/, '').slice(0, 30);
    this.f.code = code;
  }

  protected valid() {
    const f = this.f;
    if (!f.name.trim()) return false;
    if (this.editing()) return true;
    return /^[a-z][a-z0-9-]{1,29}$/.test(f.code) && !!f.adminName.trim() && /.+@.+\..+/.test(f.adminEmail) && (!f.adminPassword || f.adminPassword.length >= 8);
  }

  protected save() {
    const f = this.f, num = (v: number | null) => (v === null || (v as unknown) === '' ? null : Number(v));
    this.saving.set(true);
    const ed = this.editing();
    if (ed) {
      this.api.updateSchool(ed.id, { name: f.name, domains: f.domains, publicUrl: f.publicUrl, maxUsers: num(f.maxUsers), maxCourses: num(f.maxCourses),
        contactName: f.contactName, contactEmail: f.contactEmail, notes: f.notes }).subscribe({
        next: () => { this.saving.set(false); this.formOpen.set(false); this.toast.success('School updated'); this.load(); },
        error: () => this.saving.set(false),
      });
      return;
    }
    this.api.createSchool({ code: f.code, name: f.name, domains: f.domains, publicUrl: f.publicUrl, maxUsers: num(f.maxUsers), maxCourses: num(f.maxCourses),
      adminName: f.adminName, adminEmail: f.adminEmail, adminPassword: f.adminPassword || null, notes: f.notes }).subscribe({
      next: c => { this.saving.set(false); this.formOpen.set(false); this.created.set(c); this.load(); },
      error: () => { this.saving.set(false); this.load(); },
    });
  }

  protected suspend(s: School) {
    if (!confirm(`Suspend ${s.name}? Nobody can use its site until you activate it again. Its data is kept.`)) return;
    this.api.suspend(s.id).subscribe(() => { this.toast.success(`${s.name} suspended`); this.load(); });
  }
  protected activate(s: School) { this.api.activate(s.id).subscribe(() => { this.toast.success(`${s.name} is active again`); this.load(); }); }

  protected remove(s: School) {
    this.saving.set(true);
    this.api.deleteSchool(s.id, this.confirmCode).subscribe({
      next: () => { this.saving.set(false); this.deleting.set(null); this.toast.success(`${s.name} deleted`); this.load(); },
      error: () => this.saving.set(false),
    });
  }

  protected copyCreds(c: CreatedSchool) {
    const text = `${c.school.name} on ${c.school.address}/login\nEmail: ${c.adminEmail}\nPassword: ${c.temporaryPassword ?? '(as agreed)'}`;
    void navigator.clipboard.writeText(text).then(() => this.toast.success('Copied'));
  }
}
