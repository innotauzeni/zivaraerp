import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subject, debounceTime, switchMap, catchError, of } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BillingPeriod, Category, Course, Order, OrgPurchase, OrgQuote, PaymentMethod } from '../../core/models';
import { CatalogApi } from '../../data/catalog.api';
import { OrganizationApi } from '../../data/organization.api';
import { PaymentMethodPickerComponent } from '../../shared/payment-method-picker.component';
import { UI } from '../../shared/ui';

/** Buy seats for chosen courses or a catalog subscription, with a live quote from the API. */
@Component({
  selector: 'app-org-purchase',
  imports: [FormsModule, PaymentMethodPickerComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack">
      <div class="tabs" style="width:100%">
        <button type="button" class="tab grow" [class.active]="kind() === 'SEATS'" (click)="setKind('SEATS')"><app-icon name="armchair" [size]="16" /> Course seats</button>
        <button type="button" class="tab grow" [class.active]="kind() === 'SUBSCRIPTION'" (click)="setKind('SUBSCRIPTION')"><app-icon name="infinity" [size]="16" /> Subscription</button>
      </div>

      @if (kind() === 'SEATS') {
        <p class="muted small">Seats for specific courses. Volume discount: 10+ seats 10%, 50+ 20%, 100+ 30%. Assign seats to members after payment.</p>
        @for (row of rows(); track $index; let i = $index) {
          <div class="row seat-row">
            <select class="select" [ngModel]="row.courseId" (ngModelChange)="setRow(i, { courseId: $event })" [name]="'c' + i">
              <option [ngValue]="null" disabled>Choose a course…</option>
              @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }} · {{ c.price | money }}</option> }
            </select>
            <input class="input qty" type="number" min="1" max="10000" [ngModel]="row.quantity" (ngModelChange)="setRow(i, { quantity: +$event })" [name]="'q' + i" />
            <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="removeRow(i)" [disabled]="rows().length === 1" aria-label="Remove"><app-icon name="x" [size]="16" /></button>
          </div>
        }
        <button class="btn btn-ghost btn-sm" type="button" style="align-self:flex-start" (click)="addRow()"><app-icon name="plus" [size]="14" /> Add course</button>
      } @else {
        <p class="muted small">Members open any included course while the plan is active. Yearly plans are charged 10 months.</p>
        <div class="form-grid">
          <div class="field"><label for="ps">Seats (people)</label>
            <input id="ps" class="input" type="number" min="1" [ngModel]="seats()" (ngModelChange)="seats.set(+$event); requote()" name="seats" /></div>
          <div class="field"><label for="pp">Billing</label>
            <select id="pp" class="select" [ngModel]="period()" (ngModelChange)="period.set($event); requote()" name="period">
              <option value="MONTHLY">Monthly</option><option value="YEARLY">Yearly (2 months free)</option>
            </select></div>
          <div class="field full"><label for="pc">Includes</label>
            <select id="pc" class="select" [ngModel]="categoryId()" (ngModelChange)="categoryId.set($event); requote()" name="category">
              <option [ngValue]="null">Whole catalog</option>
              @for (c of categories(); track c.id) { <option [ngValue]="c.id">Only {{ c.name }}</option> }
            </select></div>
        </div>
      }

      @if (quote(); as q) {
        <div class="quote">
          @for (l of q.lines; track $index) {
            <div class="kv"><span class="truncate">{{ l.title }} @if (q.kind === 'SEATS') { <span class="faint">× {{ l.quantity }}</span> }
              @if (l.volumePercent) { <span class="badge success">−{{ l.volumePercent }}%</span> }</span>
              <span>{{ l.price | money: q.currency }}</span></div>
          }
          @if (q.discount > 0) { <div class="kv"><span class="muted">Volume discount</span><span class="disc">−{{ q.discount | money: q.currency }}</span></div> }
          <div class="kv total"><span>Total</span><span>{{ q.total | money: q.currency }}</span></div>
        </div>
      } @else if (quoteError()) {
        <span class="badge danger">{{ quoteError() }}</span>
      }

      <app-payment-method-picker #picker [(method)]="method" [(gatewayId)]="gatewayId" [(phone)]="phone" [allowInvoice]="true" name="org-method" />

      <button class="btn btn-primary btn-lg btn-block" type="button" (click)="buy()" [disabled]="busy() || !quote() || !picker.valid()">
        <app-icon name="lock" [size]="16" /> {{ busy() ? 'Processing…' : method() === 'INVOICE' ? 'Request invoice' : 'Pay ' + ((quote()?.total ?? 0) | money) }}
      </button>
    </div>
  `,
  styles: [`
    .grow { flex: 1; justify-content: center; }
    .seat-row .select { flex: 1; }
    .qty { width: 96px; flex: none; }
    .quote { padding: 12px 16px; border-radius: var(--radius); background: var(--surface-2); }
    .disc { color: var(--success); font-weight: 600; }
    .total { font-weight: 750; font-size: 1.1rem; }
  `],
})
export class OrgPurchaseComponent {
  private api = inject(OrganizationApi);
  private catalog = inject(CatalogApi);

  readonly orgId = input.required<number>();
  readonly initialKind = input<'SEATS' | 'SUBSCRIPTION'>('SEATS');
  readonly placed = output<Order>();

  protected readonly kind = signal<'SEATS' | 'SUBSCRIPTION'>('SEATS');
  protected readonly courses = signal<Course[]>([]);
  protected readonly categories = signal<Category[]>([]);
  protected readonly rows = signal<{ courseId: number | null; quantity: number }[]>([{ courseId: null, quantity: 10 }]);
  protected readonly seats = signal(10);
  protected readonly period = signal<BillingPeriod>('YEARLY');
  protected readonly categoryId = signal<number | null>(null);
  protected readonly quote = signal<OrgQuote | null>(null);
  protected readonly quoteError = signal<string | null>(null);
  protected readonly method = signal<PaymentMethod>('WEB');
  protected readonly phone = signal('');
  protected readonly gatewayId = signal<number | null>(null);
  protected readonly busy = signal(false);
  private readonly quote$ = new Subject<void>();

  constructor() {
    this.catalog.search({ size: 50 }).subscribe(p => this.courses.set(p.content.filter(c => c.price > 0)));
    this.catalog.categories().subscribe(c => this.categories.set(c));
    effect(() => this.kind.set(this.initialKind()));
    this.quote$.pipe(
      debounceTime(250),
      switchMap(() => {
        const body = this.body();
        if (!body) { this.quote.set(null); return of(null); }
        return this.api.quote(this.orgId(), body).pipe(catchError(err => { this.quoteError.set(err?.error?.message ?? 'Cannot price this'); return of(null); }));
      }),
      takeUntilDestroyed(),
    ).subscribe(q => { this.quote.set(q); if (q) this.quoteError.set(null); });
    this.requote();
  }

  protected setKind(k: 'SEATS' | 'SUBSCRIPTION') { this.kind.set(k); this.requote(); }
  protected addRow() { this.rows.update(r => [...r, { courseId: null, quantity: 10 }]); }
  protected removeRow(i: number) { this.rows.update(r => r.filter((_, j) => j !== i)); this.requote(); }
  protected setRow(i: number, patch: Partial<{ courseId: number | null; quantity: number }>) {
    this.rows.update(r => r.map((row, j) => (j === i ? { ...row, ...patch } : row)));
    this.requote();
  }
  protected requote() { this.quote$.next(); }

  protected buy() {
    const body = this.body();
    if (!body) return;
    this.busy.set(true);
    this.api.checkout(this.orgId(), { ...body, method: this.method(), gatewayId: this.method() === 'GATEWAY' ? this.gatewayId() : null, phone: this.phone().trim() || null }).subscribe({
      next: order => { this.busy.set(false); this.placed.emit(order); },
      error: () => this.busy.set(false),
    });
  }

  private body(): OrgPurchase | null {
    if (this.kind() === 'SEATS') {
      const items = this.rows().filter(r => r.courseId && r.quantity > 0).map(r => ({ courseId: r.courseId!, quantity: r.quantity }));
      return items.length ? { kind: 'SEATS', items } : null;
    }
    return this.seats() > 0 ? { kind: 'SUBSCRIPTION', seats: this.seats(), period: this.period(), categoryId: this.categoryId() } : null;
  }
}
