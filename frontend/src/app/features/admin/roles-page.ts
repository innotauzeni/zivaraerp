import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { MenuSection, Permission, Role, RoleDetail } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AdminApi } from '../../data/admin.api';
import { UI } from '../../shared/ui';

/** Roles list + editor: permissions (grouped by module) and the sidebar items each role sees. */
@Component({
  selector: 'app-roles-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Roles & permissions" subtitle="Control what each role can do and which menu items it sees.">
        <button class="btn btn-primary" (click)="newRole()"><app-icon name="plus" /> New role</button>
      </app-page-header>

      <div class="layout">
        <aside class="card pad-0 role-list">
          @for (r of roles(); track r.id) {
            <button class="role" [class.active]="detail()?.id === r.id" (click)="select(r.id)">
              <app-icon [name]="r.type === 'system' ? 'shield' : 'user-cog'" [size]="18" />
              <div class="stack-sm" style="gap:0;flex:1;min-width:0"><strong>{{ r.name }}</strong><span class="faint small truncate">{{ r.description || r.level }}</span></div>
              <span class="badge">{{ r.level }}</span>
            </button>
          }
        </aside>

        @if (detail(); as d) {
          <section class="stack">
            <div class="card">
              <div class="card-head">
                <h2>{{ d.name }}</h2>
                <span class="badge" [class.primary]="d.type === 'system'">{{ d.type }}</span>
                @if (d.type !== 'system') {
                  <button class="btn btn-ghost btn-sm" (click)="editInfo(d)"><app-icon name="pencil" [size]="14" /> Edit</button>
                  <button class="btn btn-danger btn-sm" (click)="remove(d)"><app-icon name="trash-2" [size]="14" /> Delete</button>
                }
              </div>
              <p class="muted">{{ d.description || 'No description' }}</p>
            </div>

            <div class="card">
              <div class="card-head">
                <h3>Permissions</h3>
                <span class="muted small">{{ perms().size }} selected</span>
                <button class="btn btn-primary btn-sm" (click)="savePermissions()" [disabled]="d.name === 'ADMIN'">Save</button>
              </div>
              @if (d.name === 'ADMIN') { <p class="hint" style="margin-bottom:12px">ADMIN always has every permission.</p> }
              <div class="groups">
                @for (g of permissionGroups(); track g.module) {
                  <div class="group">
                    <span class="label">{{ g.module }}</span>
                    @for (p of g.items; track p.id) {
                      <label class="check perm">
                        <input type="checkbox" [checked]="perms().has(p.id)" (change)="togglePerm(p.id)" [disabled]="d.name === 'ADMIN'" />
                        <span><strong>{{ p.displayName }}</strong><br /><span class="mono faint">{{ p.name }}</span></span>
                      </label>
                    }
                  </div>
                }
              </div>
            </div>

            <div class="card">
              <div class="card-head"><h3>Menu access</h3><span class="muted small">{{ menus().size }} items</span>
                <button class="btn btn-primary btn-sm" (click)="saveMenus()">Save</button></div>
              <div class="groups">
                @for (s of menuTree(); track s.id) {
                  <div class="group">
                    <span class="label"><i class="dot" [style.background]="s.color"></i>{{ s.name }}</span>
                    @for (m of s.children; track m.id) {
                      <label class="check perm">
                        <input type="checkbox" [checked]="menus().has(m.id)" (change)="toggleMenu(m.id)" />
                        <app-icon [name]="m.icon" [size]="16" /> <span>{{ m.name }} @if (m.accessName) { <span class="mono faint">· {{ m.accessName }}</span> }</span>
                      </label>
                    }
                  </div>
                }
              </div>
              <p class="hint" style="margin-top:12px">An item with a permission shown is only visible if the role also has that permission.</p>
            </div>
          </section>
        } @else {
          <div class="card"><app-empty icon="shield" title="Select a role" text="Choose a role on the left to edit it." /></div>
        }
      </div>
    </div>

    <app-modal [title]="info.id ? 'Edit role' : 'New role'" [open]="infoOpen()" (closed)="infoOpen.set(false)" [width]="460">
      @if (infoOpen()) {
        <form class="stack" (ngSubmit)="saveInfo()" #f="ngForm">
          <div class="field"><label for="rn">Name</label>
            <input id="rn" class="input" name="name" [(ngModel)]="info.name" required pattern="[A-Za-z0-9_]+" placeholder="CONTENT_REVIEWER" /></div>
          <div class="field"><label for="rl">Level</label>
            <select id="rl" class="select" name="level" [(ngModel)]="info.level">
              <option value="client">Client (learners / instructors)</option><option value="platform">Platform (staff)</option>
            </select></div>
          <div class="field"><label for="rd">Description</label>
            <input id="rd" class="input" name="description" [(ngModel)]="info.description" maxlength="255" /></div>
          <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="submit" [disabled]="f.invalid">Save</button></div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .layout { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 18px; align-items: start; }
    .role-list { position: sticky; top: calc(var(--topbar-h) + 16px); }
    .role { display: flex; align-items: center; gap: 12px; width: 100%; padding: 14px 16px; border: 0; border-bottom: 1px solid var(--border);
      background: transparent; color: var(--text); font: inherit; text-align: left; cursor: pointer; }
    .role:last-child { border-bottom: 0; }
    .role:hover { background: var(--surface-2); }
    .role.active { background: var(--primary-soft); color: var(--primary); }
    .groups { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 18px; }
    .group { display: flex; flex-direction: column; gap: 8px; }
    .perm { align-items: flex-start; padding: 6px 0; }
    .dot { width: 8px; height: 8px; border-radius: 50%; display: inline-block; margin-right: 6px; }
    @media (max-width: 900px) { .layout { grid-template-columns: 1fr; } .role-list { position: static; } }
  `],
})
export class RolesPage {
  private api = inject(AdminApi);
  private toast = inject(ToastService);

  protected readonly roles = signal<Role[]>([]);
  protected readonly permissions = signal<Permission[]>([]);
  protected readonly menuTree = signal<MenuSection[]>([]);
  protected readonly detail = signal<RoleDetail | null>(null);
  protected readonly perms = signal<Set<number>>(new Set());
  protected readonly menus = signal<Set<number>>(new Set());
  protected readonly infoOpen = signal(false);
  protected info: { id?: number; name: string; level: string; description: string | null } = { name: '', level: 'client', description: '' };

  protected readonly permissionGroups = computed(() => {
    const groups = new Map<string, Permission[]>();
    for (const p of this.permissions()) groups.set(p.module, [...(groups.get(p.module) ?? []), p]);
    return [...groups].map(([module, items]) => ({ module, items }));
  });

  constructor() {
    forkJoin([this.api.roles(), this.api.permissions(), this.api.menuTree()]).subscribe(([r, p, m]) => {
      this.roles.set(r);
      this.permissions.set(p);
      this.menuTree.set(m);
      if (r.length) this.select(r[0].id);
    });
  }

  protected select(id: number) {
    this.api.role(id).subscribe(d => this.show(d));
  }

  protected togglePerm(id: number) { this.perms.update(s => toggle(s, id)); }
  protected toggleMenu(id: number) { this.menus.update(s => toggle(s, id)); }

  protected savePermissions() {
    this.api.setRolePermissions(this.detail()!.id, [...this.perms()]).subscribe(d => { this.show(d); this.toast.success('Permissions saved'); });
  }

  protected saveMenus() {
    this.api.setRoleMenus(this.detail()!.id, [...this.menus()]).subscribe(d => { this.show(d); this.toast.success('Menu access saved'); });
  }

  protected newRole() {
    this.info = { name: '', level: 'client', description: '' };
    this.infoOpen.set(true);
  }

  protected editInfo(d: RoleDetail) {
    this.info = { id: d.id, name: d.name, level: d.level, description: d.description };
    this.infoOpen.set(true);
  }

  protected saveInfo() {
    const { id, ...body } = this.info;
    this.api.saveRole(body, id).subscribe(d => {
      this.infoOpen.set(false);
      this.toast.success('Role saved');
      this.api.roles().subscribe(r => this.roles.set(r));
      this.show(d);
    });
  }

  protected remove(d: RoleDetail) {
    if (!confirm(`Delete role ${d.name}?`)) return;
    this.api.deleteRole(d.id).subscribe(() => {
      this.toast.success('Role deleted');
      this.detail.set(null);
      this.api.roles().subscribe(r => this.roles.set(r));
    });
  }

  private show(d: RoleDetail) {
    this.detail.set(d);
    this.perms.set(new Set(d.permissionIds));
    this.menus.set(new Set(d.menuIds));
  }
}

function toggle(s: Set<number>, id: number): Set<number> {
  const n = new Set(s);
  n.has(id) ? n.delete(id) : n.add(id);
  return n;
}
