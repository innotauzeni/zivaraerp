import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth.service';
import { ToastService } from '../../core/toast.service';
import { Cashout, CoinPack, CoinSales, CoinSettings, CoinsApi, Invoice, ManualMethod, PendingPayment, Plan, Rates, Revenue } from '../../data/coins.api';
import { TutorPackage, TutorsApi } from '../../data/tutors.api';
import { PlatformApi, School } from '../../data/platform.api';
import { UI } from '../../shared/ui';

type Tab = 'overview' | 'sales' | 'payments' | 'cashouts' | 'coins' | 'schools';

/** Administration › Coins & revenue: where the money comes from, cash-outs to approve, coin prices, school plans and invoices. */
@Component({
  selector: 'app-revenue-page',
  imports: [FormsModule, DatePipe, DecimalPipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Business" title="Coins & revenue" subtitle="How the platform earns: commissions, coins, featured courses, cash-out fees and school subscriptions." />
      <div class="tabs" style="margin:18px 0 14px">
        <button class="tab" [class.active]="tab() === 'overview'" (click)="tab.set('overview')"><app-icon name="trending-up" [size]="15" /> Overview</button>
        <button class="tab" [class.active]="tab() === 'sales'" (click)="openSales()"><app-icon name="coins" [size]="15" /> Coins bought</button>
        <button class="tab" [class.active]="tab() === 'payments'" (click)="openPayments()"><app-icon name="receipt" [size]="15" /> Payments &amp; rate @if (pending().length) { <span class="dotn">{{ pending().length }}</span> }</button>
        <button class="tab" [class.active]="tab() === 'cashouts'" (click)="openCashouts()"><app-icon name="banknote" [size]="15" /> Cash-outs @if (rev()?.pendingCashouts) { <span class="dotn">{{ rev()!.pendingCashouts }}</span> }</button>
        <button class="tab" [class.active]="tab() === 'coins'" (click)="openCoins()"><app-icon name="coins" [size]="15" /> Coins</button>
        @if (rev()?.platform && isPlatform) { <button class="tab" [class.active]="tab() === 'schools'" (click)="openSchools()"><app-icon name="school" [size]="15" /> School plans &amp; invoices</button> }
      </div>

      @switch (tab()) {
        @case ('overview') {
          @if (rev(); as r) {
            <div class="grid grid-4">
              <app-stat-card label="Income (all time)" [value]="r.currency + ' ' + (r.total | number: '1.2-2')" icon="trending-up" />
              <app-stat-card label="Last 30 days" [value]="r.currency + ' ' + (r.last30 | number: '1.2-2')" icon="calendar" />
              <app-stat-card label="Coins in wallets" [value]="(r.coinsInWallets | number) ?? '0'" icon="coins" [hint]="'owed ≈ ' + r.currency + ' ' + (r.walletLiability | number: '1.2-2')" />
              <app-stat-card label="Cash-outs to pay" [value]="r.pendingCashouts" icon="banknote" [hint]="r.currency + ' ' + (r.pendingCashoutAmount | number: '1.2-2')" />
            </div>
            <div class="streams">
              @for (s of r.streams; track s.key) {
                <div class="card stream"><span class="small muted">{{ s.label }}</span><strong>{{ r.currency }} {{ s.total | number: '1.2-2' }}</strong>
                  <span class="small">+{{ s.last30 | number: '1.2-2' }} in 30 days</span><span class="faint small">{{ s.explanation }}</span></div>
              }
            </div>
            <div class="card pad-0" style="margin-top:14px">
              <table class="table">
                <thead><tr><th>Month</th><th class="num">Sales commission</th><th class="num">Coin packs sold</th><th class="num">Coin fees &amp; featured</th><th class="num">Schools</th></tr></thead>
                <tbody>@for (m of r.months; track m.month) { <tr><td>{{ m.month }}</td><td class="num">{{ m.sales | number: '1.2-2' }}</td><td class="num">{{ m.coins | number: '1.2-2' }}</td>
                  <td class="num">{{ m.fees | number: '1.2-2' }}</td><td class="num">{{ m.schools | number: '1.2-2' }}</td></tr> }</tbody>
              </table>
            </div>
            <p class="faint small">Coin pack money is shown separately: it is not income until the coins are spent (then your fee is earned) or expire.</p>
          } @else { <div class="skeleton" style="height:260px"></div> }
        }
        @case ('payments') {
          <section class="card stack">
            <h3 style="margin:0">Payments to confirm</h3>
            <p class="small muted" style="margin:0">Coin purchases paid by bank transfer, cash or mobile money. Check your statement, then confirm — the coins are added at once.</p>
            @if (!pending().length) { <p class="faint small">Nothing waiting.</p> }
            @for (x of pending(); track x.reference) {
              <div class="corow">
                <div class="d"><strong>{{ x.userName }}</strong><span class="small muted">{{ x.userEmail }} · {{ x.createdAt | date: 'd MMM HH:mm' }}</span></div>
                <div class="d"><strong>{{ x.payCurrency }} {{ x.payAmount | number: '1.2-2' }}</strong><span class="small muted">{{ x.pack }} · {{ x.coins }} coins · {{ x.method }}</span></div>
                <div class="d"><span class="small">Ref: <strong>{{ x.reference }}</strong></span><span class="small">Payer ref: {{ x.payerReference || '—' }}</span></div>
                <button class="btn btn-primary btn-sm" type="button" (click)="confirmPay(x.reference)">Confirm</button>
                <button class="btn btn-ghost btn-sm" type="button" (click)="rejectPay(x.reference)">Reject</button>
              </div>
            }
          </section>
          @if (rates(); as r) {
            <section class="card stack" style="margin-top:14px">
              <h3 style="margin:0">Exchange rate</h3>
              <p class="small muted" style="margin:0">Prices are set in {{ r.base }}. Amounts in {{ r.alt }} (invoices, bank transfers) use this rate. Last set {{ r.updatedAt | date: 'd MMM yyyy, HH:mm' }}{{ r.updatedBy ? ' by ' + r.updatedBy : '' }}.</p>
              <div class="row wrap" style="gap:8px;align-items:end">
                <label class="small">1 {{ r.base }} = <input class="input" type="number" step="0.0001" min="0" [(ngModel)]="rateValue" style="width:140px" /></label>
                <label class="small">Currency <input class="input" [(ngModel)]="altCode" maxlength="3" style="width:80px" /></label>
                <button class="btn btn-primary btn-sm" type="button" (click)="saveRate()">Save rate</button>
              </div>
              @if (rateHist().length) { <span class="faint small">Recent: @for (h of rateHist().slice(0, 6); track $index) { {{ h.rate }} ({{ h.at | date: 'd MMM' }}){{ $last ? '' : ' · ' }} }</span> }
            </section>
          }
          <section class="card stack" style="margin-top:14px">
            <div class="row"><h3 style="margin:0">Payment methods</h3><span class="spacer"></span><button class="btn btn-outline btn-sm" type="button" (click)="methods.update(m => [...m, newMethod()])"><app-icon name="plus" [size]="14" /> Add method</button></div>
            <p class="small muted" style="margin:0">How people can pay you directly. Card and mobile-money gateways are under Payment gateways.</p>
            @for (m of methods(); track $index) {
              <div class="mrow">
                <input class="input" [(ngModel)]="m.name" placeholder="Name, e.g. CBZ bank transfer" />
                <select class="select" [(ngModel)]="m.kind"><option value="BANK">Bank</option><option value="MOBILE">Mobile money</option><option value="CASH">Cash</option><option value="OTHER">Other</option></select>
                <select class="select" [(ngModel)]="m.currency"><option value="USD">USD</option><option [value]="rates()?.alt ?? 'ZWG'">{{ rates()?.alt ?? 'ZWG' }}</option></select>
                <input class="input" [(ngModel)]="m.accountDetails" placeholder="Account / merchant details" />
                <input class="input" [(ngModel)]="m.instructions" placeholder="Instructions for the payer" />
                <label class="row small" style="gap:6px"><input type="checkbox" [(ngModel)]="m.active" /> On</label>
                <button class="btn btn-primary btn-sm" type="button" (click)="saveMethod(m)">Save</button>
              </div>
            }
          </section>
        }
        @case ('cashouts') {
          <div class="row" style="gap:8px;margin-bottom:10px">
            <select class="select" style="width:auto" [(ngModel)]="coStatus" (ngModelChange)="openCashouts()"><option value="PENDING">To pay</option><option value="PAID">Paid</option><option value="REJECTED">Rejected</option><option value="">All</option></select>
          </div>
          @if (!cashouts().length) { <app-empty icon="banknote" title="Nothing here" text="Teachers' cash-out requests appear here." /> }
          @for (c of cashouts(); track c.id) {
            <div class="card corow">
              <div class="d"><strong>{{ c.userName }}</strong><span class="small muted">{{ c.userEmail }} · {{ c.createdAt | date: 'd MMM HH:mm' }}</span></div>
              <div class="d"><strong>{{ rev()?.currency }} {{ c.amount }}</strong><span class="small muted">{{ c.coins | number }} coins − {{ c.feeCoins }} fee</span></div>
              <div class="d"><strong>{{ c.method }}</strong><span class="small">{{ c.account }}</span></div>
              @if (c.status === 'PENDING') {
                <button class="btn btn-primary btn-sm" type="button" (click)="pay(c)">Mark paid</button>
                <button class="btn btn-ghost btn-sm" type="button" (click)="reject(c)">Reject</button>
              } @else { <span class="badge" [class.success]="c.status === 'PAID'" [class.danger]="c.status === 'REJECTED'">{{ c.status }}</span> }
            </div>
          }
        }
        @case ('sales') {
          @if (sales(); as cs) {
            <div class="grid grid-4" style="margin-bottom:14px">
              <app-stat-card label="Coin packs sold" [value]="cs.paidCount" icon="receipt" />
              <app-stat-card label="Money received" [value]="(rev()?.currency ?? '') + ' ' + (cs.paidTotal | number: '1.2-2')" icon="banknote" />
              <app-stat-card label="Last 30 days" [value]="(rev()?.currency ?? '') + ' ' + (cs.last30 | number: '1.2-2')" icon="trending-up" />
              <app-stat-card label="Coins sold" [value]="cs.coinsSold" icon="coins" [hint]="cs.pendingCount ? cs.pendingCount + ' waiting for payment' : ''" />
            </div>
            <div class="row" style="gap:8px;margin-bottom:10px">
              <select class="select" style="max-width:200px" [(ngModel)]="salesStatus" (ngModelChange)="openSales()" aria-label="Filter by status">
                <option value="">All</option><option value="PAID">Paid</option><option value="PENDING">Waiting for payment</option><option value="FAILED">Failed</option><option value="REFUNDED">Refunded</option></select>
            </div>
            <div class="card"><div class="table-wrap"><table class="table">
              <thead><tr><th>Date</th><th>Buyer</th><th>Pack</th><th>Coins</th><th>Amount</th><th>Paid with</th><th>Status</th></tr></thead>
              <tbody>
                @for (x of cs.sales; track x.reference) {
                  <tr><td class="small">{{ (x.paidAt ?? x.createdAt) | date: 'd MMM y, HH:mm' }}</td>
                    <td>{{ x.buyer }}<div class="faint small">{{ x.email }}</div></td>
                    <td>{{ x.pack ?? '—' }}</td><td>{{ x.coins | number }}</td>
                    <td>{{ x.currency }} {{ x.total | number: '1.2-2' }}@if (x.payCurrency && x.payCurrency !== x.currency) { <div class="faint small">{{ x.payCurrency }} {{ x.payAmount | number: '1.2-2' }}</div> }</td>
                    <td class="small">{{ x.method }}</td>
                    <td><span class="badge" [class.success]="x.status === 'PAID'" [class.info]="x.status === 'PENDING'" [class.danger]="x.status === 'FAILED'">{{ x.status }}</span></td></tr>
                } @empty { <tr><td colspan="7" class="muted">No coin purchases yet.</td></tr> }
              </tbody></table></div></div>
          }
        }
        @case ('coins') {
          @if (settings(); as s) {
            <section class="card stack">
              <h3 style="margin:0">Coin rules</h3>
              <div class="grid grid-3">
                <div class="field"><label>Coins per {{ rev()?.currency }} 1</label><input class="input" type="number" min="1" [(ngModel)]="s.coinsPerUnit" /></div>
                <div class="field"><label>Your fee on coin spending (%)</label><input class="input" type="number" min="0" max="90" [(ngModel)]="s.spendFeePercent" /></div>
                <div class="field"><label>Cash-out fee (%)</label><input class="input" type="number" min="0" max="90" [(ngModel)]="s.cashoutFeePercent" /></div>
                <div class="field"><label>Minimum cash-out (coins)</label><input class="input" type="number" min="0" [(ngModel)]="s.minCashoutCoins" /></div>
                <div class="field"><label>Featured course: coins per day</label><input class="input" type="number" min="0" [(ngModel)]="s.featureCoinsPerDay" /></div>
                <div class="field"><label>Tutoring commission (% of one lesson)</label><input class="input" type="number" min="0" max="50" [(ngModel)]="s.jobCommissionPercent" /><span class="faint small">Taken in coins from the tutor a learner chooses on a name-your-price request</span></div>
                <div class="field"><label>Minimum tutoring commission (coins)</label><input class="input" type="number" min="0" [(ngModel)]="s.jobCommissionMinCoins" /></div>
                <label class="row" style="gap:8px;align-self:end"><input type="checkbox" [(ngModel)]="s.enabled" /> Coins switched on</label>
              </div>
              <div><button class="btn btn-primary" type="button" (click)="saveSettings(s)">Save rules</button></div>
            </section>
          }
          <section class="card stack" style="margin-top:14px">
            <div class="row"><h3 style="margin:0">Coin packs</h3><span class="spacer"></span><button class="btn btn-outline btn-sm" type="button" (click)="packs.update(p => [...p, newPack()])"><app-icon name="plus" [size]="14" /> Add pack</button></div>
            @for (p of packs(); track $index) {
              <div class="packrow">
                <input class="input" [(ngModel)]="p.name" placeholder="Name" />
                <label class="small">Coins <input class="input" type="number" [(ngModel)]="p.coins" /></label>
                <label class="small">Bonus <input class="input" type="number" [(ngModel)]="p.bonusCoins" /></label>
                <label class="small">Price <input class="input" type="number" step="0.01" [(ngModel)]="p.price" /></label>
                <label class="row small" style="gap:6px"><input type="checkbox" [(ngModel)]="p.active" /> On sale</label>
                <button class="btn btn-primary btn-sm" type="button" (click)="savePack(p)">Save</button>
              </div>
            }
          </section>
          <section class="card stack" style="margin-top:14px">
            <div class="row"><h3 style="margin:0">Tutor credit packages</h3><span class="spacer"></span><button class="btn btn-outline btn-sm" type="button" (click)="tpacks.update(p => [...p, { name: '', coins: 5, acceptances: 10, active: true, sortOrder: tpacks().length + 1 }])"><app-icon name="plus" [size]="14" /> Add</button></div>
            <p class="small muted" style="margin:0">Tutors spend coins on these to accept students (1 credit = 1 student). All of it is your income.</p>
            @for (k of tpacks(); track $index) {
              <div class="packrow">
                <input class="input" [(ngModel)]="k.name" placeholder="Name" />
                <label class="small">Coins <input class="input" type="number" [(ngModel)]="k.coins" /></label>
                <label class="small">Students <input class="input" type="number" [(ngModel)]="k.acceptances" /></label>
                <span></span>
                <label class="row small" style="gap:6px"><input type="checkbox" [(ngModel)]="k.active" /> On sale</label>
                <button class="btn btn-primary btn-sm" type="button" (click)="saveTPack(k)">Save</button>
              </div>
            }
          </section>
          <section class="card stack" style="margin-top:14px">
            <h3 style="margin:0">Give or take coins</h3>
            <p class="small muted" style="margin:0">Promotions, prizes or corrections. Given coins are bonus coins (spend only).</p>
            <div class="row wrap" style="gap:8px">
              <input class="input" [(ngModel)]="adjEmail" placeholder="User's email" style="width:240px" />
              <input class="input" type="number" [(ngModel)]="adjCoins" placeholder="Coins (negative to take)" style="width:180px" />
              <input class="input" [(ngModel)]="adjNote" placeholder="Reason" style="width:220px" />
              <button class="btn btn-outline" type="button" (click)="adjust()" [disabled]="!adjEmail.trim() || !adjCoins">Apply</button>
            </div>
          </section>
        }
        @case ('schools') {
          <section class="card stack">
            <div class="row"><h3 style="margin:0">Plans</h3><span class="spacer"></span><button class="btn btn-outline btn-sm" type="button" (click)="plans.update(p => [...p, newPlan()])"><app-icon name="plus" [size]="14" /> Add plan</button></div>
            @for (p of plans(); track $index) {
              <div class="planrow">
                <input class="input" [(ngModel)]="p.name" placeholder="Name" />
                <label class="small">Monthly base <input class="input" type="number" step="0.01" [(ngModel)]="p.monthlyBase" /></label>
                <label class="small">Per learner / month <input class="input" type="number" step="0.01" [(ngModel)]="p.pricePerLearner" /></label>
                <label class="small">Max users <input class="input" type="number" [(ngModel)]="p.maxUsers" /></label>
                <label class="small">Max courses <input class="input" type="number" [(ngModel)]="p.maxCourses" /></label>
                <input class="input" [(ngModel)]="p.description" placeholder="What is included" />
                <button class="btn btn-primary btn-sm" type="button" (click)="savePlan(p)">Save</button>
              </div>
            }
          </section>
          <section class="card stack" style="margin-top:14px">
            <h3 style="margin:0">Schools on plans</h3>
            @for (s of schools(); track s.id) {
              <div class="planrow">
                <strong>{{ s.name }}</strong><span class="small muted">{{ s.stats['users'] ?? 0 }} users</span>
                <select class="select" [(ngModel)]="billing[s.id].planId"><option [ngValue]="null">No plan (free)</option>@for (p of plans(); track p.id) { <option [ngValue]="p.id">{{ p.name }}</option> }</select>
                <input class="input" [(ngModel)]="billing[s.id].billingEmail" placeholder="Billing email" />
                <button class="btn btn-outline btn-sm" type="button" (click)="assign(s)">Save</button>
              </div>
            } @empty { <p class="muted small">No schools yet.</p> }
          </section>
          <section class="card stack" style="margin-top:14px">
            <div class="row wrap" style="gap:8px"><h3 style="margin:0">Invoices</h3><span class="spacer"></span>
              <input class="input" type="month" [(ngModel)]="period" style="width:170px" />
              <button class="btn btn-primary btn-sm" type="button" (click)="generate()" [disabled]="!period">Generate for this month</button></div>
            @if (!invoices().length) { <p class="muted small">No invoices yet. Put schools on plans, then generate the month's invoices.</p> }
            @else {
              <table class="table small">
                <thead><tr><th>School</th><th>Month</th><th>Plan</th><th class="num">Learners</th><th class="num">Amount</th><th>Due</th><th>Status</th><th></th></tr></thead>
                <tbody>@for (i of invoices(); track i.id) {
                  <tr><td>{{ i.schoolName }}</td><td>{{ i.period }}</td><td>{{ i.planName }}</td><td class="num">{{ i.learners }}</td><td class="num">{{ i.amount | number: '1.2-2' }}@if (i.altAmount) { <div class="faint">{{ i.altCurrency }} {{ i.altAmount | number: '1.2-2' }}</div> }@if (i.paidCurrency) { <div class="faint">paid {{ i.paidCurrency }} {{ i.paidAmount | number: '1.2-2' }}</div> }</td>
                    <td>{{ i.dueAt | date: 'd MMM' }}</td><td><span class="badge" [class.success]="i.status === 'PAID'" [class.warning]="i.status === 'ISSUED'">{{ i.status }}</span></td>
                    <td>@if (i.status === 'ISSUED') { <button class="btn btn-ghost btn-sm" type="button" (click)="invoiceStatus(i, 'paid')">Paid</button>@if (i.altAmount) { <button class="btn btn-ghost btn-sm" type="button" (click)="invoiceStatus(i, 'paid', true)">Paid in {{ i.altCurrency }}</button> }<button class="btn btn-ghost btn-sm" type="button" (click)="invoiceStatus(i, 'void')">Void</button> }</td></tr>
                }</tbody>
              </table>
            }
          </section>
        }
      }
    </div>
  `,
  styles: [`
    .dotn { margin-left: 4px; font-size: .68rem; background: #ef4444; color: #fff; border-radius: 999px; padding: 0 6px; }
    .streams { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 12px; margin-top: 14px; }
    .stream { display: flex; flex-direction: column; gap: 3px; } .stream strong { font-size: 1.3rem; }
    .num { text-align: right; font-variant-numeric: tabular-nums; }
    .corow { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; margin-bottom: 8px; }
    .d { flex: 1; min-width: 150px; display: flex; flex-direction: column; }
    .mrow { display: grid; grid-template-columns: 1.2fr .8fr .6fr 1.4fr 1.4fr auto auto; gap: 8px; align-items: center; padding: 6px 0; border-bottom: 1px solid var(--border); }
    .packrow, .planrow { display: grid; grid-template-columns: 1.2fr repeat(4, 1fr) auto; gap: 8px; align-items: end; padding: 8px 0; border-bottom: 1px solid var(--border); }
    .planrow { grid-template-columns: 1.2fr 1fr 1fr 1fr 1fr 1.6fr auto; }
    .packrow label, .planrow label { display: flex; flex-direction: column; gap: 3px; }
    @media (max-width: 900px) { .packrow, .planrow { grid-template-columns: 1fr 1fr; } }
  `],
})
export class RevenuePage {
  private api = inject(CoinsApi);
  private platform = inject(PlatformApi);
  private toast = inject(ToastService);
  protected readonly isPlatform = inject(AuthService).can('platform.manage');
  protected readonly tab = signal<Tab>('overview');
  protected readonly rev = signal<Revenue | null>(null);
  protected readonly cashouts = signal<Cashout[]>([]);
  protected readonly settings = signal<CoinSettings | null>(null);
  protected readonly sales = signal<CoinSales | null>(null);
  protected salesStatus = '';
  protected readonly packs = signal<Partial<CoinPack>[]>([]);
  protected readonly plans = signal<Partial<Plan>[]>([]);
  protected readonly schools = signal<School[]>([]);
  protected readonly invoices = signal<Invoice[]>([]);
  protected billing: Record<number, { planId: number | null; billingEmail: string }> = {};
  protected coStatus = 'PENDING';
  protected readonly pending = signal<PendingPayment[]>([]);
  protected readonly rates = signal<Rates | null>(null);
  protected readonly rateHist = signal<{ rate: number; setBy: string; at: string }[]>([]);
  protected readonly methods = signal<Partial<ManualMethod>[]>([]);
  protected readonly tpacks = signal<Partial<TutorPackage>[]>([]);
  protected rateValue = 0;
  protected altCode = 'ZWG';
  private tutors = inject(TutorsApi);

  protected openPayments() {
    this.tab.set('payments');
    this.api.pendingPayments().subscribe(p => this.pending.set(p));
    this.api.packs().subscribe(p => { this.rates.set(p.rates); this.rateValue = p.rates.rate; this.altCode = p.rates.alt; });
    this.api.rateHistory().subscribe(h => this.rateHist.set(h));
    this.api.methods().subscribe(m => this.methods.set(m));
  }
  protected confirmPay(ref: string) {
    const note = prompt('Confirm this payment was received? Note (optional):', '');
    if (note === null) return;
    this.api.confirmPayment(ref, note).subscribe(() => { this.toast.success('Confirmed — coins added'); this.openPayments(); this.load(); });
  }
  protected rejectPay(ref: string) {
    const reason = prompt('Reason:', 'Payment not received');
    if (reason === null) return;
    this.api.rejectPayment(ref, reason).subscribe(() => { this.toast.success('Rejected'); this.openPayments(); });
  }
  protected saveRate() { this.api.setRate(Number(this.rateValue), this.altCode).subscribe(r => { this.rates.set(r); this.toast.success('Rate saved'); this.api.rateHistory().subscribe(h => this.rateHist.set(h)); }); }
  protected newMethod(): Partial<ManualMethod> { return { name: '', kind: 'BANK', currency: 'USD', accountDetails: '', instructions: '', active: true, sortOrder: this.methods().length + 1 }; }
  protected saveMethod(m: Partial<ManualMethod>) { this.api.saveMethod(m).subscribe(v => { Object.assign(m, v); this.toast.success('Payment method saved'); }); }
  protected saveTPack(k: Partial<TutorPackage>) { this.tutors.savePackage(k).subscribe(v => { Object.assign(k, v); this.toast.success('Package saved'); }); }
  protected adjEmail = '';
  protected adjCoins: number | null = null;
  protected adjNote = '';
  protected period = new Date().toISOString().slice(0, 7);

  constructor() { this.load(); }
  private load() { this.api.revenue().subscribe(r => this.rev.set(r)); }

  protected openCashouts() { this.tab.set('cashouts'); this.api.cashouts(this.coStatus).subscribe(c => this.cashouts.set(c)); }
  protected openSales() {
    this.tab.set('sales');
    this.api.coinSales(this.salesStatus).subscribe(s => this.sales.set(s));
  }

  protected openCoins() {
    this.tab.set('coins');
    this.api.packs().subscribe(p => this.settings.set({ ...p.settings }));
    this.api.allPacks().subscribe(p => this.packs.set(p));
    this.tutors.packages().subscribe(p => this.tpacks.set(p));
  }
  protected openSchools() {
    this.tab.set('schools');
    this.api.plans().subscribe(p => this.plans.set(p));
    this.platform.schools().subscribe(d => {
      this.schools.set(d.schools);
      d.schools.forEach(s => { this.billing[s.id] = { planId: null, billingEmail: '' }; this.api.schoolBilling(s.id).subscribe(b => this.billing[s.id] = { planId: b.planId, billingEmail: b.billingEmail ?? '' }); });
    });
    this.api.invoices().subscribe(i => this.invoices.set(i));
  }

  protected pay(c: Cashout) {
    const note = prompt(`Paid ${c.userName} ${this.rev()?.currency} ${c.amount} by ${c.method} ${c.account}?\nReference (optional):`, '');
    if (note === null) return;
    this.api.paid(c.id, note).subscribe(() => { this.toast.success('Marked paid — the teacher is notified'); this.openCashouts(); this.load(); });
  }
  protected reject(c: Cashout) {
    const note = prompt('Reason (the coins go back to the teacher):', '');
    if (note === null) return;
    this.api.reject(c.id, note).subscribe(() => { this.toast.success('Rejected'); this.openCashouts(); this.load(); });
  }
  protected saveSettings(s: CoinSettings) { this.api.saveSettings(s).subscribe(v => { this.settings.set({ ...v }); this.toast.success('Coin rules saved'); }); }
  protected newPack(): Partial<CoinPack> { return { name: '', coins: 100, bonusCoins: 0, price: 1, active: true, sortOrder: this.packs().length + 1 }; }
  protected savePack(p: Partial<CoinPack>) { this.api.savePack(p).subscribe(v => { Object.assign(p, v); this.toast.success('Pack saved'); }); }
  protected adjust() {
    this.api.adjust(this.adjEmail.trim(), Number(this.adjCoins), this.adjNote).subscribe(r => { this.toast.success(`Done — balance now ${r.balance} coins`); this.adjCoins = null; this.adjNote = ''; });
  }
  protected newPlan(): Partial<Plan> { return { name: '', monthlyBase: 0, pricePerLearner: 0.5, maxUsers: null, maxCourses: null, description: '', active: true, sortOrder: this.plans().length + 1 }; }
  protected savePlan(p: Partial<Plan>) { this.api.savePlan(p).subscribe(v => { Object.assign(p, v); this.toast.success('Plan saved'); }); }
  protected assign(s: School) { const b = this.billing[s.id]; this.api.assignPlan(s.id, b.planId, b.billingEmail).subscribe(() => this.toast.success(`${s.name} updated — its limits follow the plan`)); }
  protected generate() { this.api.generate(this.period).subscribe(i => { this.invoices.set(i); this.toast.success(`${i.length} invoice(s) for ${this.period}`); }); }
  protected invoiceStatus(i: Invoice, s: 'paid' | 'void', alt = false) {
    let cur: string | undefined, amt: string | undefined;
    if (s === 'paid') {
      cur = alt ? i.altCurrency ?? undefined : this.rev()?.currency;
      const v = prompt(`Amount received in ${cur}:`, String(alt ? i.altAmount : i.amount));
      if (v === null) return;
      amt = v;
    }
    this.api.invoiceStatus(i.id, s, cur, amt).subscribe(() => { this.api.invoices().subscribe(x => this.invoices.set(x)); this.load(); }); }
}
