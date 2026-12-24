import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Order, OrderStatus } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CommerceApi } from '../../data/commerce.api';
import { UI } from '../../shared/ui';

/** One orders table for two routes: /purchases (scope "mine") and /admin/orders (scope "all", with refunds). */
@Component({
  selector: 'app-orders-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header [title]="admin ? 'Orders' : 'Purchase history'"
                       [subtitle]="admin ? 'Every order and payment on the platform.' : 'Your orders and receipts.'">
        @if (admin) {
          <div class="tabs">
            @for (s of statuses; track s.label) {
              <button class="tab" [class.active]="status() === s.value" (click)="setStatus(s.value)">{{ s.label }}</button>
            }
          </div>
        }
      </app-page-header>

      <div class="card pad-0">
        @if (loaded() && !orders().length) {
          <app-empty icon="receipt" title="No orders yet" [text]="admin ? 'Orders will appear here.' : 'Courses you buy will appear here.'">
            @if (!admin) { <a class="btn btn-primary" routerLink="/courses">Browse courses</a> }
          </app-empty>
        } @else {
          <div class="table-wrap">
            <table class="table">
              <thead><tr>
                <th>Order</th>@if (admin) { <th>Buyer</th> }<th>Courses</th><th>Method</th><th>Status</th><th class="right">Total</th>@if (admin) { <th></th> }
              </tr></thead>
              <tbody>
                @for (o of orders(); track o.reference) {
                  <tr>
                    <td><a class="mono small" [routerLink]="['/checkout/return']" [queryParams]="{ reference: o.reference }">{{ o.reference }}</a>
                      <br /><span class="faint small">{{ o.createdAt | ago }}</span></td>
                    @if (admin) { <td class="small">{{ o.buyerEmail }}</td> }
                    <td class="small">{{ titles(o) }}@if (o.organizationName) { <br /><span class="badge warning">{{ o.organizationName }}</span> }</td>
                    <td><span class="badge">{{ o.method }}</span></td>
                    <td><span class="badge" [class]="'badge ' + (o.status | tone)">{{ o.status }}</span></td>
                    <td class="right">
                      <strong>{{ o.total | money: o.currency }}</strong>
                      @if (o.discountTotal > 0) { <br /><span class="faint small">{{ o.couponCode }} −{{ o.discountTotal | money: o.currency }}</span> }
                    </td>
                    @if (admin) {
                      <td class="right">
                        @if (o.status === 'PENDING' && o.method === 'INVOICE' && canConfirm) {
                          <button class="btn btn-success btn-sm" (click)="confirmInvoice(o)">Confirm payment</button>
                        }
                        @if (o.status === 'PAID' && canRefund) {
                          <button class="btn btn-danger btn-sm" (click)="refund(o)">Refund</button>
                        }
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (admin && totalPages() > 1) {
            <div class="row pager">
              <button class="btn btn-outline btn-sm" [disabled]="page() === 0" (click)="go(-1)">Previous</button>
              <span class="muted small">Page {{ page() + 1 }} of {{ totalPages() }}</span>
              <button class="btn btn-outline btn-sm" [disabled]="page() + 1 >= totalPages()" (click)="go(1)">Next</button>
            </div>
          }
        }
      </div>
    </div>
  `,
  styles: [`.pager { justify-content: center; padding: 14px; border-top: 1px solid var(--border); }`],
})
export class OrdersPage {
  private commerce = inject(CommerceApi);
  private toast = inject(ToastService);
  protected readonly admin = inject(ActivatedRoute).snapshot.data['scope'] === 'all';
  private readonly auth = inject(AuthService);
  protected readonly canRefund = this.auth.can('orders.refund');
  protected readonly canConfirm = this.auth.can('orders.confirm');

  protected readonly orders = signal<Order[]>([]);
  protected readonly loaded = signal(false);
  protected readonly status = signal<OrderStatus | null>(null);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(1);
  protected readonly statuses: { label: string; value: OrderStatus | null }[] = [
    { label: 'All', value: null }, { label: 'Paid', value: 'PAID' }, { label: 'Pending', value: 'PENDING' },
    { label: 'Failed', value: 'FAILED' }, { label: 'Refunded', value: 'REFUNDED' },
  ];

  constructor() { this.load(); }

  protected titles(o: Order) { return o.items.map(i => i.title).join(', '); }

  protected setStatus(s: OrderStatus | null) { this.status.set(s); this.page.set(0); this.load(); }
  protected go(step: number) { this.page.update(p => p + step); this.load(); }

  protected refund(o: Order) {
    if (!confirm(`Refund ${o.reference}? The buyer loses access. Return the money from your Paynow dashboard.`)) return;
    this.commerce.refund(o.reference).subscribe(updated => {
      this.orders.update(list => list.map(x => (x.reference === o.reference ? updated : x)));
      this.toast.success('Order refunded');
    });
  }

  protected confirmInvoice(o: Order) {
    const note = prompt(`Bank transfer reference for ${o.reference} (${o.organizationName ?? o.buyerEmail}):`, '');
    if (note === null) return;
    this.commerce.confirmInvoice(o.reference, note).subscribe(updated => {
      this.orders.update(list => list.map(x => (x.reference === o.reference ? updated : x)));
      this.toast.success('Payment confirmed — access activated');
    });
  }

  private load() {
    if (this.admin) {
      this.commerce.allOrders({ status: this.status(), page: this.page(), size: 20 }).subscribe(p => {
        this.orders.set(p.content);
        this.totalPages.set(Math.max(1, p.totalPages));
        this.loaded.set(true);
      });
    } else {
      this.commerce.myOrders().subscribe(o => { this.orders.set(o); this.loaded.set(true); });
    }
  }
}
