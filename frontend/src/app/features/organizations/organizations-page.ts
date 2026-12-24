import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { OrgInvitation, OrgSummary, OrgType } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { OrganizationApi } from '../../data/organization.api';
import { MenuStore } from '../../layout/menu.store';
import { UI } from '../../shared/ui';

/** "Business": my organisations, pending invitations, create a new organisation. */
@Component({
  selector: 'app-organizations-page',
  imports: [FormsModule, RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Business" title="Organisations"
                       subtitle="Train your team or students: buy seats for chosen courses or a subscription to the catalog.">
        <button class="btn btn-primary" (click)="openCreate()"><app-icon name="plus" /> New organisation</button>
      </app-page-header>

      @if (invitations().length) {
        <section class="card invites">
          <div class="card-head"><h2>Invitations</h2><span class="badge warning">{{ invitations().length }}</span></div>
          @for (i of invitations(); track i.memberId) {
            <div class="kv">
              <span class="row"><span class="org-icon"><app-icon [name]="typeIcon(i.type)" /></span>
                <span class="stack-sm" style="gap:0"><strong>{{ i.organizationName }}</strong>
                  <span class="faint small">Invited as {{ i.role.toLowerCase() }} · {{ i.invitedAt | ago }}</span></span></span>
              <span class="row">
                <button class="btn btn-ghost btn-sm" (click)="decline(i)">Decline</button>
                <button class="btn btn-primary btn-sm" (click)="accept(i)">Accept</button>
              </span>
            </div>
          }
        </section>
      }

      @if (loaded() && !orgs().length) {
        <div class="card">
          <app-empty icon="building-2" title="No organisations yet"
                     text="Create one for your company or institution, or ask your organisation admin to invite you.">
            <button class="btn btn-primary" (click)="openCreate()">Create organisation</button>
          </app-empty>
        </div>
      }

      <div class="grid grid-3">
        @for (o of orgs(); track o.id) {
          <a class="card org" [routerLink]="['/organizations', o.id]">
            <div class="row">
              <span class="org-icon lg"><app-icon [name]="typeIcon(o.type)" [size]="22" /></span>
              <div class="stack-sm" style="gap:2px;min-width:0">
                <strong class="truncate">{{ o.name }}</strong>
                <span class="faint small">{{ o.type === 'COMPANY' ? 'Company' : 'Institution' }}</span>
              </div>
            </div>
            <div class="row">
              <span class="badge" [class.primary]="o.myRole === 'ADMIN'">{{ o.myRole === 'ADMIN' ? 'Admin' : 'Member' }}</span>
              <span class="spacer"></span>
              <span class="muted small"><app-icon name="users" [size]="14" /> {{ o.members }}</span>
            </div>
          </a>
        }
      </div>
    </div>

    <app-modal title="New organisation" [open]="createOpen()" (closed)="createOpen.set(false)" [width]="480">
      @if (createOpen()) {
        <form class="stack" (ngSubmit)="create()" #f="ngForm">
          <div class="tabs" style="width:100%">
            <button type="button" class="tab" style="flex:1;justify-content:center" [class.active]="form.type === 'COMPANY'" (click)="form.type = 'COMPANY'">
              <app-icon name="briefcase" [size]="16" /> Company</button>
            <button type="button" class="tab" style="flex:1;justify-content:center" [class.active]="form.type === 'INSTITUTION'" (click)="form.type = 'INSTITUTION'">
              <app-icon name="school" [size]="16" /> Institution</button>
          </div>
          <div class="field"><label for="on">Name</label><input id="on" class="input" name="name" [(ngModel)]="form.name" required maxlength="150" /></div>
          <div class="field"><label for="oe">Billing email</label>
            <input id="oe" class="input" type="email" name="email" [(ngModel)]="form.contactEmail" required email />
            <span class="hint">Shown on invoices.</span></div>
          <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="submit" [disabled]="f.invalid">Create</button></div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .org { display: flex; flex-direction: column; gap: 16px; color: inherit; transition: transform .2s var(--ease), box-shadow .2s; }
    .org:hover { text-decoration: none; transform: translateY(-2px); box-shadow: var(--shadow); }
    .org-icon { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; flex: none; background: var(--warning-soft); color: var(--warning); }
    .org-icon.lg { width: 46px; height: 46px; border-radius: 13px; }
    .invites { border-color: color-mix(in srgb, var(--warning) 40%, var(--border)); }
  `],
})
export class OrganizationsPage {
  private api = inject(OrganizationApi);
  private toast = inject(ToastService);
  private router = inject(Router);
  private menu = inject(MenuStore);

  protected readonly orgs = signal<OrgSummary[]>([]);
  protected readonly invitations = signal<OrgInvitation[]>([]);
  protected readonly loaded = signal(false);
  protected readonly createOpen = signal(false);
  protected form = { name: '', type: 'COMPANY' as OrgType, contactEmail: '' };

  constructor() { this.load(); }

  protected typeIcon(t: OrgType) { return t === 'COMPANY' ? 'briefcase' : 'school'; }

  protected openCreate() {
    this.form = { name: '', type: 'COMPANY', contactEmail: '' };
    this.createOpen.set(true);
  }

  protected create() {
    this.api.save(this.form).subscribe(d => {
      this.createOpen.set(false);
      this.toast.success(`${d.organization.name} created`);
      this.router.navigate(['/organizations', d.organization.id]);
    });
  }

  protected accept(i: OrgInvitation) {
    this.api.accept(i.memberId).subscribe(o => { this.toast.success(`You joined ${o.name}`); this.load(); this.menu.load().subscribe(); });
  }

  protected decline(i: OrgInvitation) {
    this.api.decline(i.memberId).subscribe(() => this.load());
  }

  private load() {
    this.api.mine().subscribe(o => { this.orgs.set(o); this.loaded.set(true); });
    this.api.invitations().subscribe(i => this.invitations.set(i));
  }
}
