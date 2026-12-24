import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Order, OrgDetail, OrgMember, OrgProgressRow, OrgRole, OrgSubscription, SeatLicense } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { OrganizationApi } from '../../data/organization.api';
import { UI, clientPage } from '../../shared/ui';
import { OrgPurchaseComponent } from './org-purchase.component';

type Tab = 'overview' | 'members' | 'seats' | 'plan' | 'billing' | 'progress';

/** One organisation's workspace. Admin tabs are hidden from ordinary members. */
@Component({
  selector: 'app-organization-page',
  imports: [FormsModule, RouterLink, DatePipe, OrgPurchaseComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './organization-page.html',
  styles: [`
    .assign { display: flex; gap: 8px; }
    .assign .select { flex: 1; }
    .chip-user { display: inline-flex; align-items: center; gap: 6px; padding: 4px 6px 4px 4px; border-radius: 999px; background: var(--surface-2); font-size: .82rem; }
    .chip-user .avatar { width: 22px; height: 22px; font-size: .62rem; }
    .chip-user button { border: 0; background: none; color: var(--text-faint); cursor: pointer; padding: 0 2px; }
    .plan { background: var(--hero); color: #fff; border: 0; }
    .plan .muted, .plan .faint { color: rgba(255,255,255,.8); }
    .invite-box { min-height: 90px; }
  `],
})
export class OrganizationPage {
  private api = inject(OrganizationApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  readonly id = input.required<string>();
  protected readonly orgId = computed(() => Number(this.id()));
  protected readonly detail = signal<OrgDetail | null>(null);
  protected readonly isAdmin = computed(() => this.detail()?.organization.myRole === 'ADMIN');
  protected readonly tab = signal<Tab>('overview');
  protected readonly members = signal<OrgMember[]>([]);
  protected readonly licenses = signal<SeatLicense[]>([]);
  protected readonly subscriptions = signal<OrgSubscription[]>([]);
  protected readonly orders = signal<Order[]>([]);
  protected readonly progress = signal<OrgProgressRow[]>([]);
  protected readonly progressPage = signal(0);
  protected readonly progressSize = signal(20);
  protected readonly progressTotal = signal(0);
  protected readonly progressTotals = signal({ enrollments: 0, completed: 0 });
  protected readonly progressFilter = signal<'all' | 'done' | 'active'>('all');
  protected progressQ = '';
  // members: filtered and paged in the browser (the seat picker needs the full list)
  protected readonly memberQ = signal('');
  protected readonly memberStatus = signal<'' | 'ACTIVE' | 'INVITED'>('');
  protected readonly memberPage = signal(0);
  protected readonly memberSize = signal(20);
  protected readonly filteredMembers = computed(() => {
    const q = this.memberQ().toLowerCase().trim(), st = this.memberStatus();
    return this.members().filter(m => (!st || m.status === st)
      && (!q || m.email.toLowerCase().includes(q) || (m.fullName ?? '').toLowerCase().includes(q)));
  });
  protected readonly memberView = computed(() => clientPage(this.filteredMembers(), this.memberPage(), this.memberSize()));
  protected readonly buyOpen = signal<null | 'SEATS' | 'SUBSCRIPTION'>(null);
  protected readonly activeMembers = computed(() => this.members().filter(m => m.status === 'ACTIVE'));
  protected readonly Math = Math;
  protected inviteText = '';
  protected inviteRole: OrgRole = 'MEMBER';
  protected assignTo: Record<number, number | null> = {};

  protected readonly tabs = computed(() => {
    const all: { id: Tab; label: string; icon: string; admin: boolean }[] = [
      { id: 'overview', label: 'Overview', icon: 'layout-dashboard', admin: false },
      { id: 'members', label: 'Members', icon: 'users', admin: true },
      { id: 'seats', label: 'Seats', icon: 'armchair', admin: false },
      { id: 'plan', label: 'Subscription', icon: 'infinity', admin: false },
      { id: 'billing', label: 'Billing', icon: 'receipt', admin: true },
      { id: 'progress', label: 'Progress', icon: 'trending-up', admin: true },
    ];
    return all.filter(t => !t.admin || this.isAdmin());
  });

  constructor() {
    effect(() => { this.orgId(); this.reload(); });
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    const id = this.orgId();
    if (t === 'members' || t === 'seats') this.loadMembers();
    if (t === 'seats') this.api.licenses(id).subscribe(l => this.licenses.set(l));
    if (t === 'plan') this.api.subscriptions(id).subscribe(s => this.subscriptions.set(s));
    if (t === 'billing') this.api.orders(id).subscribe(o => this.orders.set(o));
    if (t === 'progress') this.loadProgress(0);
  }

  // ---------- progress ----------
  protected loadProgress(page: number) {
    const f = this.progressFilter();
    this.api.progress(this.orgId(), { q: this.progressQ, completed: f === 'all' ? null : f === 'done', page, size: this.progressSize() })
      .subscribe(p => {
        this.progress.set(p.rows.content);
        this.progressTotal.set(p.rows.totalElements);
        this.progressPage.set(p.rows.number);
        this.progressTotals.set({ enrollments: p.totalEnrollments, completed: p.completedEnrollments });
      });
  }

  private progressTimer: ReturnType<typeof setTimeout> | undefined;
  protected searchProgress(q: string) {
    clearTimeout(this.progressTimer);
    this.progressTimer = setTimeout(() => { this.progressQ = q; this.loadProgress(0); }, 300);
  }

  // ---------- members ----------
  protected invite() {
    const emails = this.inviteText.split(/[\s,;]+/).map(e => e.trim()).filter(Boolean);
    if (!emails.length) return;
    this.api.invite(this.orgId(), emails, this.inviteRole).subscribe(m => {
      this.members.set(m);
      this.inviteText = '';
      this.toast.success(`Invited ${emails.length} ${emails.length === 1 ? 'person' : 'people'} — they accept from their account`);
      this.reload();
    });
  }

  protected setRole(m: OrgMember, role: OrgRole) {
    this.api.setRole(this.orgId(), m.id, role).subscribe(updated => {
      this.members.update(list => list.map(x => (x.id === m.id ? updated : x)));
      this.toast.success('Role updated');
    });
  }

  protected remove(m: OrgMember) {
    if (!confirm(`Remove ${m.fullName ?? m.email}? Their seats are freed and they lose access given by this organisation.`)) return;
    this.api.removeMember(this.orgId(), m.id).subscribe(() => { this.toast.success('Member removed'); this.loadMembers(); this.reload(); });
  }

  // ---------- seats ----------
  protected unassignedMembers(l: SeatLicense) {
    const taken = new Set(l.assignees.map(a => a.userId));
    return this.activeMembers().filter(m => m.userId && !taken.has(m.userId));
  }

  protected assign(l: SeatLicense) {
    const memberId = this.assignTo[l.id];
    if (!memberId) return;
    this.api.assign(this.orgId(), l.id, memberId).subscribe(updated => {
      this.replaceLicense(updated);
      this.assignTo[l.id] = null;
      this.toast.success('Seat assigned');
      this.reload();
    });
  }

  protected unassign(l: SeatLicense, userId: number) {
    if (!confirm('Free this seat? The member loses access to the course.')) return;
    this.api.unassign(this.orgId(), l.id, userId).subscribe(updated => { this.replaceLicense(updated); this.reload(); });
  }

  // ---------- buying ----------
  protected placed(order: Order) {
    this.buyOpen.set(null);
    if (order.redirectUrl && order.status === 'PENDING') {
      window.location.href = order.redirectUrl;
      return;
    }
    this.router.navigate(['/checkout/return'], { queryParams: { reference: order.reference } });
  }

  private replaceLicense(l: SeatLicense) {
    this.licenses.update(list => list.map(x => (x.id === l.id ? l : x)));
  }

  private loadMembers() {
    if (this.isAdmin()) this.api.members(this.orgId()).subscribe(m => this.members.set(m));
  }

  private reload() {
    this.api.detail(this.orgId()).subscribe(d => this.detail.set(d));
  }
}
