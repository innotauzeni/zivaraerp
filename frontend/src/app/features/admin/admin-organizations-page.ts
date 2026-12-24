import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { formatMoney } from '../../shared/format';
import { OrgSubscription, OrgSummary } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { OrganizationApi } from '../../data/organization.api';
import { UI } from '../../shared/ui';

/** Platform admin: every organisation, active subscriptions and the instructor revenue share. */
@Component({
  selector: 'app-admin-organizations-page',
  imports: [RouterLink, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Organisations" subtitle="Companies and institutions, their plans and the instructor revenue share." />

      <section class="card pad-0">
        <div class="card-head" style="padding:20px 20px 0"><h2>Active subscriptions</h2></div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Organisation</th><th>Plan</th><th>Seats</th><th>Ends</th><th class="right">Paid</th><th></th></tr></thead>
            <tbody>
              @for (s of subscriptions(); track s.id) {
                <tr>
                  <td class="strong">{{ s.organizationName }}</td>
                  <td class="small">{{ s.categoryName ?? 'Whole catalog' }} · {{ s.period.toLowerCase() }}</td>
                  <td>{{ s.seatsUsed }} / {{ s.seats }}</td>
                  <td class="small">{{ s.endsAt | date: 'mediumDate' }}</td>
                  <td class="right strong">{{ s.amount | money }}</td>
                  <td class="right">
                    @if (s.distributedAt) { <span class="badge success">Shared {{ s.distributedAt | ago }}</span> }
                    @else { <button class="btn btn-primary btn-sm" (click)="distribute(s)">Share revenue</button> }
                  </td>
                </tr>
              } @empty { <tr><td colspan="6"><app-empty icon="infinity" title="No active subscriptions" /></td></tr> }
            </tbody>
          </table>
        </div>
        <p class="hint" style="padding:12px 20px">“Share revenue” pays the instructor share of the subscription into instructor earnings,
          split by the lesson time members completed in each instructor's courses. Do it once, usually at the end of the period.</p>
      </section>

      <section class="card pad-0">
        <div class="card-head" style="padding:20px 20px 0"><h2>All organisations</h2></div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Name</th><th>Type</th><th>Members</th><th>Billing email</th><th>Created</th></tr></thead>
            <tbody>
              @for (o of orgs(); track o.id) {
                <tr>
                  <td><a class="strong" [routerLink]="['/organizations', o.id]">{{ o.name }}</a></td>
                  <td><span class="badge">{{ o.type === 'COMPANY' ? 'Company' : 'Institution' }}</span></td>
                  <td>{{ o.members }}</td>
                  <td class="small">{{ o.contactEmail }}</td>
                  <td class="small">{{ o.createdAt | ago }}</td>
                </tr>
              } @empty { <tr><td colspan="5"><app-empty icon="building-2" title="No organisations yet" /></td></tr> }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
})
export class AdminOrganizationsPage {
  private api = inject(OrganizationApi);
  private toast = inject(ToastService);
  protected readonly orgs = signal<OrgSummary[]>([]);
  protected readonly subscriptions = signal<OrgSubscription[]>([]);

  constructor() { this.load(); }

  protected distribute(s: OrgSubscription) {
    if (!confirm(`Share ${formatMoney(s.amount)} from ${s.organizationName} with instructors now? This can only be done once.`)) return;
    this.api.distribute(s.id).subscribe(lines => {
      this.toast.success('Shared: ' + lines.map(l => `${l.instructorName} ${formatMoney(l.net)}`).join(', '));
      this.load();
    });
  }

  private load() {
    this.api.all().subscribe(o => this.orgs.set(o));
    this.api.activeSubscriptions().subscribe(s => this.subscriptions.set(s));
  }
}
