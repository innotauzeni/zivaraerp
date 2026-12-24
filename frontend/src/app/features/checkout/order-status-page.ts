import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { CartStore } from '../../core/cart.store';
import { Order } from '../../core/models';
import { CommerceApi } from '../../data/commerce.api';
import { UI } from '../../shared/ui';

/** Where Paynow sends the buyer back (and where mobile payments wait). Polls while the order is pending. */
@Component({
  selector: 'app-order-status-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <div class="card box">
        @if (order(); as o) {
          <div class="icon" [class]="'icon ' + tone()">
            @switch (o.status) {
              @case ('PAID') { <app-icon name="circle-check" [size]="40" /> }
              @case ('PENDING') { <app-spinner [size]="40" /> }
              @default { <app-icon name="circle-x" [size]="40" /> }
            }
          </div>
          <h1>{{ heading() }}</h1>
          <p class="muted">{{ message() }}</p>
          @if (o.status === 'PENDING' && o.instructions) {
            <div class="instructions"><app-icon [name]="o.method === 'INVOICE' ? 'landmark' : 'smartphone'" /> {{ o.instructions }}</div>
          }
          @if (o.organizationName) { <span class="badge warning"><app-icon name="building-2" [size]="13" /> {{ o.organizationName }}</span> }

          <div class="summary">
            <div class="kv"><span class="muted">Reference</span><span class="mono">{{ o.reference }}</span></div>
            @for (i of o.items; track $index) {
              <div class="kv"><span class="truncate">{{ i.title }}{{ i.quantity > 1 ? ' × ' + i.quantity : '' }}</span><span>{{ i.price | money: o.currency }}</span></div>
            }
            @if (o.discountTotal > 0) { <div class="kv"><span class="muted">Discount{{ o.couponCode ? ' (' + o.couponCode + ')' : '' }}</span><span>−{{ o.discountTotal | money: o.currency }}</span></div> }
            <div class="kv strong"><span>Total</span><span>{{ o.total | money: o.currency }}</span></div>
          </div>

          <div class="row wrap" style="justify-content:center">
            @if (o.status === 'PAID') {
              @if (o.organizationId) {
                <a class="btn btn-primary" [routerLink]="['/organizations', o.organizationId]"><app-icon name="building-2" /> Back to organisation</a>
              } @else if (o.items[0]?.courseId; as cid) { <a class="btn btn-primary" [routerLink]="['/learn', cid]"><app-icon name="play" /> Start learning</a> }
              <a class="btn btn-outline" routerLink="/my-learning">My learning</a>
            } @else if (o.status === 'PENDING') {
              @if (o.method === 'INVOICE') { <button class="btn btn-outline" (click)="print()"><app-icon name="printer" /> Print invoice</button> }
              @else { <button class="btn btn-outline" (click)="check()">Check again</button> }
            } @else {
              <a class="btn btn-primary" routerLink="/cart">Back to cart</a>
            }
          </div>
        } @else if (isGatewayTest) {
          <app-empty [icon]="cancelledTest ? 'circle-x' : 'circle-check'" [title]="cancelledTest ? 'Gateway test cancelled' : 'Gateway test finished'"
            [text]="cancelledTest ? 'You cancelled on the payment page. No order exists for test payments.' : 'The payment page worked and sent you back to Zivara. Test payments do not create orders — check the payment in your gateway dashboard (e.g. Stripe → Payments, test mode).'">
            <a class="btn btn-primary" routerLink="/admin/payment-gateways">Back to payment gateways</a>
          </app-empty>
        } @else if (missing()) {
          <app-empty icon="receipt" title="Order not found" text="We couldn't find that order.">
            <a class="btn btn-primary" routerLink="/purchases">My purchases</a>
          </app-empty>
        } @else {
          <app-spinner [size]="36" />
        }
      </div>
    </div>
  `,
  styles: [`
    .wrap { display: grid; place-items: center; padding: 24px 0; }
    .box { width: 100%; max-width: 520px; display: flex; flex-direction: column; align-items: center; gap: 14px; text-align: center; padding: 36px 28px; }
    .icon { width: 84px; height: 84px; border-radius: 50%; display: grid; place-items: center; background: var(--surface-2); }
    .icon.success { background: var(--success-soft); color: var(--success); }
    .icon.danger { background: var(--danger-soft); color: var(--danger); }
    .instructions { display: flex; gap: 10px; align-items: center; padding: 12px 14px; border-radius: 12px; background: var(--info-soft); color: var(--accent); font-weight: 500; }
    .summary { width: 100%; text-align: left; padding: 12px 16px; border-radius: var(--radius); background: var(--surface-2); }
  `],
})
export class OrderStatusPage {
  private commerce = inject(CommerceApi);
  private cart = inject(CartStore);
  private reference = inject(ActivatedRoute).snapshot.queryParamMap.get('reference') ?? '';
  private timer?: ReturnType<typeof setTimeout>;
  private attempts = 0;

  protected readonly order = signal<Order | null>(null);
  protected readonly missing = signal(false);
  /** Admin "Test" button payments come back with a TEST- reference and have no order. */
  protected readonly isGatewayTest = this.reference.startsWith('TEST-');
  protected readonly cancelledTest = inject(ActivatedRoute).snapshot.queryParamMap.has('cancelled');
  protected readonly tone = computed(() => ({ PAID: 'success', PENDING: '', FAILED: 'danger', CANCELLED: 'danger', REFUNDED: 'danger' }[this.order()?.status ?? 'PENDING']));
  protected readonly heading = computed(() => ({
    PAID: 'Payment successful', PENDING: this.order()?.method === 'INVOICE' ? 'Invoice issued' : 'Waiting for payment', FAILED: 'Payment failed', CANCELLED: 'Payment cancelled', REFUNDED: 'Order refunded',
  }[this.order()?.status ?? 'PENDING']));
  protected readonly message = computed(() => {
    const o = this.order();
    if (!o) return '';
    if (o.status === 'PAID') return 'Your courses are unlocked. Happy learning!';
    if (o.status === 'PENDING') return o.method === 'INVOICE' ? 'Pay by bank transfer; access starts once we confirm the payment.' : 'Complete the payment and this page will update automatically.';
    return o.failureReason ?? 'The payment did not go through.';
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
    this.check();
  }

  protected print() { window.print(); }

  protected check() {
    clearTimeout(this.timer);
    if (this.isGatewayTest) return;
    this.commerce.order(this.reference, true).subscribe({
      next: o => {
        this.order.set(o);
        if (o.status === 'PAID') this.cart.load().subscribe();
        // poll every 4s for up to ~5 minutes while pending
        if (o.status === 'PENDING' && o.method !== 'INVOICE' && ++this.attempts < 75) this.timer = setTimeout(() => this.check(), 4000);
      },
      error: () => this.missing.set(true),
    });
  }
}
