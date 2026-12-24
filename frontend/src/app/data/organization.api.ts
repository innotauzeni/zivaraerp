import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  DistributionLine, Order, OrgDetail, OrgInvitation, OrgMember, OrgProgressPage, OrgPurchase, OrgQuote, OrgRole,
  OrgSubscription, OrgSummary, OrgType, SeatLicense,
} from '../core/models';

/** Organisations: members, seats, subscriptions, purchases and reports. */
@Injectable({ providedIn: 'root' })
export class OrganizationApi {
  private api = inject(ApiService);

  mine() { return this.api.get<OrgSummary[]>('/organizations/mine'); }
  all() { return this.api.get<OrgSummary[]>('/organizations'); }
  detail(id: number) { return this.api.get<OrgDetail>(`/organizations/${id}`); }
  save(body: { name: string; type: OrgType; contactEmail: string }, id?: number) {
    return id ? this.api.put<OrgDetail>(`/organizations/${id}`, body) : this.api.post<OrgDetail>('/organizations', body);
  }

  members(id: number) { return this.api.get<OrgMember[]>(`/organizations/${id}/members`); }
  invite(id: number, emails: string[], role: OrgRole) { return this.api.post<OrgMember[]>(`/organizations/${id}/members`, { emails, role }); }
  setRole(id: number, memberId: number, role: OrgRole) { return this.api.put<OrgMember>(`/organizations/${id}/members/${memberId}`, { role }); }
  removeMember(id: number, memberId: number) { return this.api.delete(`/organizations/${id}/members/${memberId}`); }

  invitations() { return this.api.get<OrgInvitation[]>('/organizations/invitations'); }
  accept(memberId: number) { return this.api.post<OrgSummary>(`/organizations/invitations/${memberId}/accept`); }
  decline(memberId: number) { return this.api.delete(`/organizations/invitations/${memberId}`); }

  licenses(id: number) { return this.api.get<SeatLicense[]>(`/organizations/${id}/licenses`); }
  assign(id: number, licenseId: number, memberId: number) {
    return this.api.post<SeatLicense>(`/organizations/${id}/licenses/${licenseId}/assignments`, { memberId });
  }
  unassign(id: number, licenseId: number, userId: number) {
    return this.api.delete<SeatLicense>(`/organizations/${id}/licenses/${licenseId}/assignments/${userId}`);
  }

  subscriptions(id: number) { return this.api.get<OrgSubscription[]>(`/organizations/${id}/subscriptions`); }
  activeSubscriptions() { return this.api.get<OrgSubscription[]>('/organizations/subscriptions/active'); }
  distribute(subscriptionId: number) { return this.api.post<DistributionLine[]>(`/organizations/subscriptions/${subscriptionId}/distribute`); }

  quote(id: number, body: OrgPurchase) { return this.api.post<OrgQuote>(`/organizations/${id}/quote`, body, true); }
  checkout(id: number, body: OrgPurchase) { return this.api.post<Order>(`/organizations/${id}/checkout`, body); }
  orders(id: number) { return this.api.get<Order[]>(`/organizations/${id}/orders`); }
  progress(id: number, opts: { q?: string; courseId?: number | null; completed?: boolean | null; page?: number; size?: number } = {}) {
    return this.api.get<OrgProgressPage>(`/organizations/${id}/progress`, { ...opts });
  }
}
