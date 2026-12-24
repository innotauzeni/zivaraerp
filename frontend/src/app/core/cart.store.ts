import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { ApiService } from './api.service';
import { Cart } from './models';
import { ToastService } from './toast.service';

/** Shared cart state so the top-bar badge and the cart page stay in sync. */
@Injectable({ providedIn: 'root' })
export class CartStore {
  private api = inject(ApiService);
  private toast = inject(ToastService);

  readonly cart = signal<Cart | null>(null);
  readonly count = computed(() => this.cart()?.itemCount ?? 0);
  readonly courseIds = computed(() => new Set(this.cart()?.items.map(i => i.courseId) ?? []));

  load(coupon?: string | null): Observable<Cart> {
    return this.api.get<Cart>('/cart', { coupon }).pipe(tap(c => this.cart.set(c)));
  }

  add(courseId: number, title?: string): Observable<Cart> {
    return this.api.post<Cart>('/cart/items', { courseId }).pipe(tap(c => {
      this.cart.set(c);
      this.toast.success(`${title ?? 'Course'} added to cart`);
    }));
  }

  remove(courseId: number): Observable<Cart> {
    return this.api.delete<Cart>(`/cart/items/${courseId}`).pipe(tap(c => this.cart.set(c)));
  }

  reset() { this.cart.set(null); }
}
