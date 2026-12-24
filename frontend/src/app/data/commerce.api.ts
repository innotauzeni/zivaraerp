import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  CheckoutRequest, Coupon, CouponRequest, Earning, EarningsSummary, InstructorBalance, Order, OrderStatus, Page, Payout,
} from '../core/models';

/** Checkout, orders, coupons, earnings and payouts. */
@Injectable({ providedIn: 'root' })
export class CommerceApi {
  private api = inject(ApiService);

  // orders
  checkout(body: CheckoutRequest) { return this.api.post<Order>('/checkout', body); }
  myOrders() { return this.api.get<Order[]>('/orders/me'); }
  order(reference: string, silent = false) { return this.api.get<Order>(`/orders/${reference}`, undefined, silent); }
  allOrders(p: { status?: OrderStatus | null; page?: number; size?: number }) { return this.api.get<Page<Order>>('/orders', p); }
  refund(reference: string) { return this.api.post<Order>(`/orders/${reference}/refund`); }
  confirmInvoice(reference: string, note: string) { return this.api.post<Order>(`/orders/${reference}/confirm-payment`, { note }); }

  // coupons (the API scopes the list: admins see all, instructors their own)
  coupons() { return this.api.get<Coupon[]>('/coupons'); }
  saveCoupon(body: CouponRequest, id?: number) {
    return id ? this.api.put<Coupon>(`/coupons/${id}`, body) : this.api.post<Coupon>('/coupons', body);
  }
  deleteCoupon(id: number) { return this.api.delete(`/coupons/${id}`); }

  // earnings
  earningsSummary() { return this.api.get<EarningsSummary>('/earnings/me/summary'); }
  earnings(page = 0, size = 20) { return this.api.get<Page<Earning>>('/earnings/me', { page, size }); }
  myPayouts() { return this.api.get<Payout[]>('/payouts/me'); }
  balances() { return this.api.get<InstructorBalance[]>('/earnings/instructors'); }
  payouts() { return this.api.get<Payout[]>('/payouts'); }
  createPayout(body: { instructorId: number; reference: string | null; note: string | null }) {
    return this.api.post<Payout>('/payouts', body);
  }
}
