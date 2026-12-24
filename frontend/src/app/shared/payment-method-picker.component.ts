import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { PaymentMethod, PaymentOption } from '../core/models';
import { IconComponent } from './icon.component';

/**
 * "Pay with" list, loaded from the server: the gateways the admin switched on (Stripe, PayPal, EcoCash…)
 * plus built-in methods (Paynow when configured, invoice for organisations, test in development).
 */
@Component({
  selector: 'app-payment-method-picker',
  imports: [FormsModule, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="label">Pay with</span>
    @if (loading()) {
      <div class="skeleton" style="height:64px"></div>
    } @else if (!options().length) {
      <div class="none">No payment methods are available yet. Please contact the site administrator.</div>
    } @else {
      <div class="methods" role="radiogroup">
        @for (m of options(); track m.key) {
          <label class="method" [class.active]="selectedKey() === m.key">
            <input type="radio" [name]="name()" [checked]="selectedKey() === m.key" (change)="choose(m)" />
            <app-icon [name]="m.icon" />
            <span class="stack-sm" style="gap:0;flex:1"><strong>{{ m.label }}</strong><span class="faint small">{{ m.hint }}</span></span>
            @if (m.testMode && m.method === 'GATEWAY') { <span class="badge warning">Test mode</span> }
          </label>
        }
      </div>
    }
    @if (isMobile()) {
      <div class="field">
        <label [for]="name() + '-phone'">Mobile number</label>
        <input [id]="name() + '-phone'" class="input" placeholder="0771234567" inputmode="tel"
               [ngModel]="phone()" (ngModelChange)="phone.set($event)" [name]="name() + '-phone'" />
      </div>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 10px; }
    .methods { display: flex; flex-direction: column; gap: 8px; }
    .method { display: flex; align-items: center; gap: 12px; padding: 12px; border: 1.5px solid var(--border); border-radius: 12px; cursor: pointer; transition: all .15s; }
    .method input { display: none; }
    .method.active { border-color: var(--primary); background: var(--primary-soft); }
    .method.active app-icon { color: var(--primary); }
    .none { padding: 12px; border-radius: 12px; background: var(--warning-soft); color: var(--warning); font-size: .9rem; }
  `],
})
export class PaymentMethodPickerComponent {
  private api = inject(ApiService);

  readonly method = model<PaymentMethod>('WEB');
  readonly gatewayId = model<number | null>(null);
  readonly phone = model('');
  /** Organisation purchases: shows invoices and organisation-only gateways. */
  readonly allowInvoice = input(false);
  readonly name = input('method');

  protected readonly options = signal<PaymentOption[]>([]);
  protected readonly loading = signal(true);
  protected readonly selected = signal<PaymentOption | null>(null);
  protected readonly selectedKey = computed(() => this.selected()?.key ?? null);

  readonly isMobile = computed(() => this.selected()?.requiresPhone ?? false);
  /** Ready to pay: something chosen, and mobile methods need a valid Zimbabwean number. */
  readonly valid = computed(() => !!this.selected() && (!this.isMobile() || /^07\d{8}$/.test(this.phone().trim())));

  constructor() {
    effect(() => {
      const organization = this.allowInvoice();
      untracked(() => {
        this.loading.set(true);
        this.api.get<PaymentOption[]>('/payments/options', { organization }, true).subscribe({
          next: opts => {
            this.options.set(opts);
            this.loading.set(false);
            const current = opts.find(o => o.method === this.method() && (o.method !== 'GATEWAY' || o.gatewayId === this.gatewayId()));
            const first = current ?? opts[0];
            if (first) this.choose(first); else this.selected.set(null);
          },
          error: () => this.loading.set(false),
        });
      });
    });
  }

  protected choose(o: PaymentOption) {
    this.selected.set(o);
    this.method.set(o.method);
    this.gatewayId.set(o.gatewayId);
  }
}
