import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Earning, EarningsSummary, Payout } from '../../core/models';
import { CommerceApi } from '../../data/commerce.api';
import { formatMoney } from '../../shared/format';
import { BarChartComponent, UI } from '../../shared/ui';

@Component({
  selector: 'app-earnings-page',
  imports: [...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="Earnings" [subtitle]="s() ? 'You keep ' + s()!.sharePercent + '% of every sale.' : ''" />

      @if (s(); as s) {
        <div class="grid grid-4">
          <app-stat-card label="Available balance" [value]="money(s.availableBalance)" icon="wallet" tone="var(--success)" hint="Paid in the next payout" />
          <app-stat-card label="Lifetime earnings" [value]="money(s.lifetimeNet)" icon="trending-up" />
          <app-stat-card label="Paid out" [value]="money(s.paidOut)" icon="banknote" tone="var(--accent)" />
          <app-stat-card label="Sales" [value]="s.salesCount" icon="shopping-bag" tone="var(--warning)" />
        </div>

        <div class="split">
          <section class="card">
            <div class="card-head"><h2>Monthly earnings</h2></div>
            <app-bar-chart [data]="chart()" ariaLabel="Monthly net earnings" />
          </section>
          <section class="card">
            <div class="card-head"><h2>By course</h2></div>
            @for (c of s.byCourse; track c.title) {
              <div class="kv"><span class="truncate">{{ c.title }}</span><span class="muted small">{{ c.sales }} sales · <strong>{{ c.net | money }}</strong></span></div>
            } @empty { <p class="muted small">No sales yet.</p> }
          </section>
        </div>
      }

      <div class="grid grid-2">
        <section class="card pad-0">
          <div class="card-head" style="padding:20px 20px 0"><h2>Transactions</h2></div>
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>Course</th><th>Status</th><th class="right">Net</th></tr></thead>
              <tbody>
                @for (e of earnings(); track e.id) {
                  <tr>
                    <td><span class="strong">{{ e.courseTitle }}</span><br />
                      <span class="faint small">{{ e.type === 'SALE' ? 'Sale' : 'Refund adjustment' }} · {{ e.createdAt | ago }} · gross {{ e.gross | money }}</span></td>
                    <td><span class="badge" [class]="'badge ' + (e.status | tone)">{{ e.status }}</span></td>
                    <td class="right strong" [class.neg]="e.net < 0">{{ e.net | money }}</td>
                  </tr>
                } @empty { <tr><td colspan="3" class="muted">No transactions yet.</td></tr> }
              </tbody>
            </table>
          </div>
        </section>

        <section class="card pad-0">
          <div class="card-head" style="padding:20px 20px 0"><h2>Payouts</h2></div>
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>Date</th><th>Reference</th><th class="right">Amount</th></tr></thead>
              <tbody>
                @for (p of payouts(); track p.id) {
                  <tr><td class="small">{{ p.createdAt | ago }}</td><td class="mono small">{{ p.reference || '—' }}</td><td class="right strong">{{ p.amount | money: p.currency }}</td></tr>
                } @empty { <tr><td colspan="3" class="muted">No payouts yet.</td></tr> }
              </tbody>
            </table>
          </div>
        </section>
      </div>
    </div>
  `,
  styles: [`.neg { color: var(--danger); }`],
})
export class EarningsPage {
  protected readonly s = signal<EarningsSummary | null>(null);
  protected readonly earnings = signal<Earning[]>([]);
  protected readonly payouts = signal<Payout[]>([]);
  protected readonly chart = computed(() => BarChartComponent.monthly(this.s()?.monthly ?? [], 'net'));
  protected readonly money = (v: number) => formatMoney(v);

  constructor() {
    const api = inject(CommerceApi);
    api.earningsSummary().subscribe(s => this.s.set(s));
    api.earnings(0, 50).subscribe(p => this.earnings.set(p.content));
    api.myPayouts().subscribe(p => this.payouts.set(p));
  }
}
