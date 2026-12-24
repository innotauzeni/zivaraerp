import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { CartStore } from '../../core/cart.store';
import { Cart, PaymentMethod } from '../../core/models';
import { ApiService } from '../../core/api.service';
import { CommerceApi } from '../../data/commerce.api';
import { UI } from '../../shared/ui';
import { PaymentMethodPickerComponent } from '../../shared/payment-method-picker.component';

/**
 * Cart + checkout in one page. With ?buy=<courseId> it checks out just that course ("buy now")
 * without touching the cart.
 */
@Component({
  selector: 'app-cart-page',
  imports: [FormsModule, RouterLink, PaymentMethodPickerComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header [title]="buyNowId() ? 'Checkout' : 'Your cart'"
                       [subtitle]="buyNowId() ? 'Buying one course' : (cartStore.count() + ' course' + (cartStore.count() === 1 ? '' : 's'))" />

      @if (view(); as c) {
        @if (!c.items.length) {
          <div class="card"><app-empty icon="shopping-cart" title="Your cart is empty" text="Find a course you love and add it here.">
            <a class="btn btn-primary" routerLink="/courses">Browse courses</a></app-empty></div>
        } @else {
          <div class="split">
            <section class="card pad-0">
              @for (i of c.items; track i.courseId) {
                <div class="item">
                  <div class="thumb">@if (i.thumbnailUrl) { <img [src]="i.thumbnailUrl" alt="" /> } @else { <app-icon name="graduation-cap" /> }</div>
                  <div class="stack-sm" style="flex:1;min-width:0;gap:2px">
                    <a [routerLink]="['/courses', i.courseId]" class="strong truncate">{{ i.title }}</a>
                    <span class="faint small">{{ i.instructorName }}</span>
                  </div>
                  <div class="price">
                    @if (i.discount > 0) { <s class="faint small">{{ i.listPrice | money }}</s> }
                    <strong>{{ i.price | money }}</strong>
                  </div>
                  @if (!buyNowId()) {
                    <button class="btn btn-ghost btn-icon btn-sm" (click)="remove(i.courseId)" aria-label="Remove"><app-icon name="trash-2" [size]="16" /></button>
                  }
                </div>
              }
            </section>

            <aside class="card summary">
              <h2>Order summary</h2>
              <div class="coupon row">
                <input class="input" placeholder="Coupon code" [(ngModel)]="couponInput" name="coupon" (keyup.enter)="applyCoupon()" />
                <button class="btn btn-outline" (click)="applyCoupon()" [disabled]="!couponInput.trim()">Apply</button>
              </div>
              @if (c.couponCode) {
                <span class="badge success"><app-icon name="ticket-percent" [size]="13" /> {{ c.couponCode }} applied
                  <button class="x" (click)="clearCoupon()" aria-label="Remove coupon">×</button></span>
              } @else if (c.couponMessage) {
                <span class="badge danger">{{ c.couponMessage }}</span>
              }

              <div>
                <div class="kv"><span class="muted">Subtotal</span><span>{{ c.subtotal | money: c.currency }}</span></div>
                @if (c.discount > 0) { <div class="kv"><span class="muted">Discount</span><span class="disc">−{{ c.discount | money: c.currency }}</span></div> }
                <div class="kv total"><span>Total</span><span>{{ c.total | money: c.currency }}</span></div>
              </div>

              @if (c.total > 0) {
                <app-payment-method-picker [(method)]="method" [(gatewayId)]="gatewayId" [(phone)]="phone" />
              }

              <button class="btn btn-primary btn-lg btn-block" (click)="checkout(c)" [disabled]="busy() || (c.total > 0 && !(picker()?.valid() ?? true))">
                <app-icon name="lock" [size]="16" /> {{ busy() ? 'Processing…' : c.total > 0 ? 'Pay ' + (c.total | money: c.currency) : 'Get for free' }}
              </button>
              <p class="faint small center">Payments are processed securely by Paynow.</p>
            </aside>
          </div>
        }
      } @else {
        <div class="skeleton" style="height:240px"></div>
      }
    </div>
  `,
  styles: [`
    .item { display: flex; align-items: center; gap: 14px; padding: 16px 20px; border-bottom: 1px solid var(--border); }
    .item:last-child { border-bottom: 0; }
    .thumb { width: 104px; aspect-ratio: 16/9; border-radius: 10px; overflow: hidden; flex: none; display: grid; place-items: center; color: #fff; background: var(--hero); }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .price { display: flex; flex-direction: column; align-items: flex-end; }
    .summary { position: sticky; top: calc(var(--topbar-h) + 16px); display: flex; flex-direction: column; gap: 14px; }
    .coupon .input { text-transform: uppercase; }
    .x { border: 0; background: none; color: inherit; cursor: pointer; font-size: 1rem; line-height: 1; padding: 0 0 0 4px; }
    .disc { color: var(--success); font-weight: 600; }
    .total { font-size: 1.15rem; font-weight: 750; }
    .center { text-align: center; }
  `],
})
export class CartPage {
  protected cartStore = inject(CartStore);
  private api = inject(ApiService);
  private commerce = inject(CommerceApi);
  private router = inject(Router);

  protected readonly buyNowId = signal<number | null>(Number(inject(ActivatedRoute).snapshot.queryParamMap.get('buy')) || null);
  private readonly buyNowView = signal<Cart | null>(null);
  protected readonly view = computed(() => (this.buyNowId() ? this.buyNowView() : this.cartStore.cart()));
  protected readonly busy = signal(false);
  protected readonly method = signal<PaymentMethod>('WEB');
  protected readonly gatewayId = signal<number | null>(null);
  protected readonly phone = signal('');
  protected couponInput = '';
  private appliedCoupon: string | null = null;

  protected readonly picker = viewChild(PaymentMethodPickerComponent);

  constructor() {
    this.refresh();
  }

  protected applyCoupon() {
    this.appliedCoupon = this.couponInput.trim() || null;
    this.refresh();
  }

  protected clearCoupon() {
    this.couponInput = '';
    this.appliedCoupon = null;
    this.refresh();
  }

  protected remove(courseId: number) {
    this.cartStore.remove(courseId).subscribe(() => this.appliedCoupon && this.refresh());
  }

  protected checkout(c: Cart) {
    this.busy.set(true);
    this.commerce.checkout({
      method: this.method(),
      gatewayId: this.method() === 'GATEWAY' ? this.gatewayId() : null,
      phone: this.picker()?.isMobile() ? this.phone().trim() : null,
      courseIds: this.buyNowId() ? [this.buyNowId()!] : null,
      couponCode: c.couponCode,
    }).subscribe({
      next: order => {
        if (order.redirectUrl && order.status === 'PENDING') {
          window.location.href = order.redirectUrl; // Paynow hosted page; returns to /checkout/return
          return;
        }
        this.cartStore.load().subscribe();
        this.router.navigate(['/checkout/return'], { queryParams: { reference: order.reference } });
      },
      error: () => this.busy.set(false),
    });
  }

  /** Cart: reload with the coupon preview. Buy-now: price just that course with the same API rules. */
  private refresh() {
    if (this.buyNowId()) {
      this.api.get<Cart>("/cart/quote", { courseIds: this.buyNowId(), coupon: this.appliedCoupon }).subscribe(c => this.buyNowView.set(c));
    } else {
      this.cartStore.load(this.appliedCoupon).subscribe();
    }
  }
}
