import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Role, User } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AdminApi } from '../../data/admin.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

/** User list with search/filter and "add user"; details, roles, status and passwords live on the user page. */
@Component({
  selector: 'app-users-page',
  imports: [FormsModule, RouterLink, AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Users" [subtitle]="total() + ' account' + (total() === 1 ? '' : 's')">
        <div class="input-group" style="width:240px">
          <app-icon class="icon-left" name="search" [size]="16" />
          <input class="input" placeholder="Search name or email" [ngModel]="q" (ngModelChange)="search$.next($event)" />
        </div>
        <select class="select" style="width:150px" [ngModel]="statusFilter()" (ngModelChange)="statusFilter.set($event); load(0)" aria-label="Status">
          <option value="">Any status</option><option value="ACTIVE">Active</option><option value="DISABLED">Disabled</option>
        </select>
        <select class="select" style="width:160px" [ngModel]="roleFilter()" (ngModelChange)="roleFilter.set($event); load(0)" aria-label="Role">
          <option value="">All roles</option>
          @for (r of roleNames(); track r) { <option [value]="r">{{ r }}</option> }
        </select>
        @if (canManage) { <button class="btn btn-primary" (click)="openCreate()"><app-icon name="user-plus" /> Add user</button> }
      </app-page-header>

      <div class="card pad-0">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>User</th><th>Roles</th><th>Status</th><th>Last sign-in</th><th>Joined</th><th></th></tr></thead>
            <tbody>
              @for (u of users(); track u.id) {
                <tr class="clickable" (click)="open(u)">
                  <td><div class="row"><app-avatar [name]="u.fullName" />
                    <div class="stack-sm" style="gap:0"><strong>{{ u.fullName }}</strong><span class="faint small">{{ u.email }}</span></div></div></td>
                  <td><div class="row wrap" style="gap:6px">@for (r of u.roles; track r) { <span class="badge primary">{{ r }}</span> }</div></td>
                  <td><span class="badge" [class]="'badge ' + (u.status | tone)">{{ u.status }}</span></td>
                  <td class="small">{{ u.lastLoginAt ? (u.lastLoginAt | ago) : 'never' }}</td>
                  <td class="small">{{ u.createdAt | ago }}</td>
                  <td class="right"><a class="btn btn-ghost btn-sm" [routerLink]="['/admin/users', u.id]" (click)="$event.stopPropagation()">View <app-icon name="chevron-right" [size]="14" /></a></td>
                </tr>
              } @empty { <tr><td colspan="6">@if (loading()) { <div class="skeleton" style="height:160px"></div> } @else { <app-empty icon="users" title="No users match" /> }</td></tr> }
            </tbody>
          </table>
        </div>
        <app-paginator [page]="page()" [size]="size()" [total]="total()" [sizes]="[10, 20, 50, 100]"
                       (pageChange)="load($event)" (sizeChange)="size.set($event); load(0)" />
      </div>
    </div>

    <app-modal title="Add user" [open]="createOpen()" (closed)="createOpen.set(false)" [width]="500">
      @if (createOpen()) {
        @if (created(); as c) {
          <div class="stack">
            <app-empty icon="user-check" [title]="c.name + ' was added'" text="Share these sign-in details securely. The password won't be shown again." />
            <div class="kv"><span class="muted">Email</span><span class="mono">{{ c.email }}</span></div>
            @if (c.password) {
              <div class="kv"><span class="muted">Temporary password</span><span class="row"><span class="mono strong">{{ c.password }}</span>
                <button class="btn btn-outline btn-sm" (click)="copy(c.email + ' / ' + c.password)"><app-icon name="copy" [size]="14" /> Copy</button></span></div>
            }
            <div class="row"><span class="spacer"></span>
              <button class="btn btn-ghost" (click)="createOpen.set(false)">Close</button>
              <a class="btn btn-primary" [routerLink]="['/admin/users', c.id]">Open profile</a></div>
          </div>
        } @else {
          <form class="stack" (ngSubmit)="create()" #f="ngForm">
            <div class="field"><label for="cn">Full name</label><input id="cn" class="input" name="n" [(ngModel)]="form.fullName" required maxlength="100" /></div>
            <div class="field"><label for="ce">Email</label><input id="ce" class="input" type="email" name="e" [(ngModel)]="form.email" required email /></div>
            <div class="field"><label for="cp">Password</label>
              <input id="cp" class="input" type="text" name="p" [(ngModel)]="form.password" minlength="8" placeholder="Leave empty to generate one" autocomplete="off" /></div>
            <div class="field"><span class="label">Roles</span>
              <div class="row wrap" style="gap:8px">
                @for (r of roles(); track r.id) {
                  <label class="chip" [class.active]="form.roleIds.has(r.id)">
                    <input type="checkbox" hidden [checked]="form.roleIds.has(r.id)" (change)="toggleRole(r.id)" />{{ r.name }}</label>
                }
              </div>
              <span class="hint">Defaults to STUDENT when none is picked.</span></div>
            @if (!form.password) {
              <label class="row" style="gap:8px"><input type="checkbox" name="welcome" [(ngModel)]="form.sendWelcomeEmail" />
                Email them a link to set their own password <span class="faint small">(needs email set up in Branding & email)</span></label>
            }
            <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()">Add user</button></div>
          </form>
        }
      }
    </app-modal>
  `,
  styles: [`.clickable { cursor: pointer; }`],
})
export class UsersPage {
  private api = inject(AdminApi);
  private toast = inject(ToastService);
  private router = inject(Router);
  protected readonly canManage = inject(AuthService).can('users.manage');

  protected readonly users = signal<User[]>([]);
  protected readonly roles = signal<Role[]>([]);
  protected q = '';
  protected readonly search$ = new Subject<string>();
  protected readonly roleFilter = signal('');
  protected readonly statusFilter = signal('');
  protected readonly roleNames = signal<string[]>(['ADMIN', 'INSTRUCTOR', 'STUDENT']);
  protected readonly page = signal(0);
  protected readonly size = signal(20);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly createOpen = signal(false);
  protected readonly busy = signal(false);
  protected readonly created = signal<{ id: number; name: string; email: string; password: string | null } | null>(null);
  protected form = { fullName: '', email: '', password: '', roleIds: new Set<number>(), sendWelcomeEmail: true };


  constructor() {
    this.load(0);
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.q = q; this.load(0); });
    if (this.canManage) this.api.roles().subscribe(r => { this.roles.set(r); this.roleNames.set(r.map(x => x.name).sort()); });
  }

  protected open(u: User) { this.router.navigate(['/admin/users', u.id]); }

  protected openCreate() {
    this.form = { fullName: '', email: '', password: '', roleIds: new Set(), sendWelcomeEmail: true };
    this.created.set(null);
    this.createOpen.set(true);
  }

  protected toggleRole(id: number) {
    const s = new Set(this.form.roleIds);
    s.has(id) ? s.delete(id) : s.add(id);
    this.form.roleIds = s;
  }

  protected create() {
    this.busy.set(true);
    this.api.createUser({ fullName: this.form.fullName, email: this.form.email, password: this.form.password || null, roleIds: [...this.form.roleIds], sendWelcomeEmail: !this.form.password && this.form.sendWelcomeEmail })
      .subscribe({
        next: res => {
          this.busy.set(false);
          this.created.set({ id: res.user.id, name: res.user.fullName, email: res.user.email, password: res.temporaryPassword });
          this.load(0);
        },
        error: () => this.busy.set(false),
      });
  }

  protected copy(text: string) {
    navigator.clipboard?.writeText(text).then(() => this.toast.success('Copied'));
  }

  protected load(page: number) {
    this.loading.set(true);
    this.api.users({ q: this.q, role: this.roleFilter(), status: this.statusFilter(), page, size: this.size() }).subscribe({
      next: p => { this.users.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }
}
