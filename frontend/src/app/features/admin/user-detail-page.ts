import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ApiService } from '../../core/api.service';
import { LoginEvent, Role, UserDetail } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AdminApi } from '../../data/admin.api';
import { AvatarComponent, LoginHistoryComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

type Tab = 'overview' | 'learning' | 'purchases' | 'security';

/** Admin view of one user: edit details, roles, status, password, sessions, learning and purchases. */
@Component({
  selector: 'app-user-detail-page',
  imports: [FormsModule, DatePipe, RouterLink, AvatarComponent, LoginHistoryComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './user-detail-page.html',
  styles: [`
    .danger-outline { color: var(--danger); border-color: color-mix(in srgb, var(--danger) 45%, transparent); }
    .head { display: flex; align-items: center; gap: 18px; flex-wrap: wrap; }
    .role-opt { display: flex; align-items: center; gap: 10px; padding: 10px 12px; border: 1.5px solid var(--border); border-radius: 12px; cursor: pointer; }
    .role-opt.on { border-color: var(--primary); background: var(--primary-soft); }
    .temp { font-family: ui-monospace, Consolas, monospace; font-size: 1.1rem; font-weight: 700; padding: 10px 14px; border-radius: 10px;
      background: var(--warning-soft); color: var(--warning); letter-spacing: .05em; }
  `],
})
export class UserDetailPage {
  private api = inject(AdminApi);
  private toast = inject(ToastService);
  private auth = inject(AuthService);
  private http = inject(ApiService);
  private router = inject(Router);
  protected readonly deleting = signal(false);

  readonly id = input.required<string>();
  protected readonly userId = computed(() => Number(this.id()));
  protected readonly d = signal<UserDetail | null>(null);
  protected readonly roles = signal<Role[]>([]);
  protected readonly logins = signal<LoginEvent[]>([]);
  protected readonly tab = signal<Tab>('overview');
  protected readonly canManage = this.auth.can('users.manage');
  protected readonly canImpersonate = this.auth.can('users.impersonate');
  protected readonly isSelf = computed(() => this.auth.user()?.id === this.userId());
  protected readonly selectedRoles = signal<Set<number>>(new Set());
  protected readonly tempPassword = signal<string | null>(null);
  protected form = { fullName: '', email: '', headline: '' as string | null, phone: '' as string | null };
  protected newPassword = '';

  constructor() {
    if (this.canManage) this.api.roles().subscribe(r => { this.roles.set(r); this.syncRoles(); });
    effect(() => { this.userId(); this.load(); });
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    if (t === 'security') this.api.userLogins(this.userId(), 0, 50).subscribe(p => this.logins.set(p.content));
  }

  protected save() {
    this.api.updateUser(this.userId(), this.form).subscribe(() => { this.toast.success('User saved'); this.load(); });
  }

  protected toggleRole(id: number) {
    this.selectedRoles.update(s => { const n = new Set(s); n.has(id) ? n.delete(id) : n.add(id); return n; });
  }

  protected saveRoles() {
    this.api.setUserRoles(this.userId(), [...this.selectedRoles()]).subscribe(() => { this.toast.success('Roles updated'); this.load(); });
  }

  protected toggleStatus() {
    const p = this.d()!.profile;
    const next = p.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
    if (next === 'DISABLED' && !confirm(`Disable ${p.fullName}? They are signed out and can't sign in.`)) return;
    this.api.setUserStatus(this.userId(), next).subscribe(() => { this.toast.success(`Account ${next.toLowerCase()}`); this.load(); });
  }

  /** Deletes only users without teaching/financial history; otherwise offers to disable them. */
  protected deleteUser() {
    const p = this.d()!.profile;
    this.deleting.set(true);
    this.api.deletionCheck(this.userId()).subscribe({
      next: c => {
        this.deleting.set(false);
        if (!c.deletable) {
          if (p.status === 'ACTIVE' && confirm(`${c.message}\n\nDisable the account now?`)) {
            this.api.setUserStatus(this.userId(), 'DISABLED').subscribe(() => { this.toast.success('Account disabled'); this.load(); });
          } else if (p.status !== 'ACTIVE') {
            this.toast.info(c.message ?? 'This account cannot be deleted');
          }
          return;
        }
        if (!confirm(`Permanently delete ${p.fullName} (${p.email})?\n\nTheir enrollments, progress, certificates, reviews and messages are removed. This cannot be undone.`)) return;
        this.deleting.set(true);
        this.api.deleteUser(this.userId()).subscribe({
          next: () => { this.toast.success(`${p.fullName} was deleted`); this.router.navigate(['/admin/users']); },
          error: () => this.deleting.set(false),
        });
      },
      error: () => this.deleting.set(false),
    });
  }

  /** Empty = generate a temporary password and show it once. */
  protected signInAs() {
    const p = this.d()?.profile;
    if (!p) return;
    const reason = prompt(`Sign in as ${p.fullName}?\n\nYou will see and do everything as them for up to an hour. Their password and sign-in settings stay locked. This is logged.\n\nReason (optional):`);
    if (reason === null) return;
    this.http.post<{ accessToken: string; fullName: string; email: string }>(`/admin/impersonate/${p.id}`, { reason }).subscribe(r =>
      this.auth.startActingAs(r.accessToken, { name: r.fullName, email: r.email }).subscribe(() => this.router.navigateByUrl('/dashboard')));
  }

  protected resetPassword() {
    const pw = this.newPassword.trim();
    if (pw && pw.length < 8) { this.toast.error('Use at least 8 characters'); return; }
    this.api.resetPassword(this.userId(), pw || null).subscribe(res => {
      this.tempPassword.set(res.temporaryPassword);
      this.newPassword = '';
      this.toast.success('Password reset — the user was signed out everywhere');
      this.load();
    });
  }

  protected signOutEverywhere() {
    this.api.signOutEverywhere(this.userId()).subscribe(() => { this.toast.success('Signed out of all devices'); this.load(); });
  }

  protected copy(text: string) {
    navigator.clipboard?.writeText(text).then(() => this.toast.success('Copied'));
  }

  private load() {
    this.api.userDetail(this.userId()).subscribe(d => {
      this.d.set(d);
      const p = d.profile;
      this.form = { fullName: p.fullName, email: p.email, headline: p.headline ?? '', phone: p.phone ?? '' };
      this.syncRoles();
    });
  }

  private syncRoles() {
    const names = this.d()?.profile.roles ?? [];
    this.selectedRoles.set(new Set(this.roles().filter(r => names.includes(r.name)).map(r => r.id)));
  }
}
