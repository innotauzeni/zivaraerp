import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Order, PaymentMethod } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CoinPack, CoinsApi, ManualMethod, Rates, TX_LABELS, Wallet } from '../../data/coins.api';
import { PaymentMethodPickerComponent } from '../../shared/payment-method-picker.component';
import { UI } from '../../shared/ui';

/** Wallet: Zivara Coins balance, buying coin packs, history and (for teachers) cashing out earned coins. */
@Component({
  selector: 'app-wallet-page',
  imports: [FormsModule, DatePipe, DecimalPipe, PaymentMethodPickerComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Learning" title="Wallet" subtitle="Zivara Coins: buy courses and live-class tickets, tip your teachers, and cash out what you earn." />
      @if (wallet(); as w) {
        <div class="balance card">
          <div class="big"><span class="coin">🪙</span><strong>{{ w.total | number }}</strong><span>coins · worth about {{ value(w.total) }}</span></div>
          <div class="pots">
            <div><strong>{{ w.bought | number }}</strong><span>bought</span></div>
            <div><strong>{{ w.bonus | number }}</strong><span>bonus</span></div>
            <div><strong>{{ w.earned | number }}</strong><span>earned (can cash out)</span></div>
          </div>
        </div>

        <h3 class="sub">Buy coins</h3>
        <div class="packs">
          @for (p of packs(); track p.id) {
            <button type="button" class="card pack" [class.on]="chosen()?.id === p.id" (click)="chosen.set(p)">
              <strong class="pname">{{ p.name }}</strong>
              <span class="pcoins">🪙 {{ p.coins | number }}</span>
              @if (p.bonusCoins) { <span class="badge success">+{{ p.bonusCoins }} bonus</span> }
              <span class="price">{{ w.currency }} {{ p.price | number: '1.2-2' }}</span>
              @if (rates(); as r) { <span class="small muted">≈ {{ r.alt }} {{ p.price * r.rate | number: '1.2-2' }}</span> }
            </button>
          }
        </div>
        @if (chosen(); as p) {
          <div class="card pay">
            <strong>Pay for {{ p.name }} ({{ p.coins + p.bonusCoins | number }} coins)</strong>
            @if (manual().length) {
              <div class="seg"><label><input type="radio" name="how" [checked]="how() === 'online'" (change)="how.set('online')" /> Pay online now</label>
                <label><input type="radio" name="how" [checked]="how() === 'manual'" (change)="how.set('manual')" /> Bank transfer, cash or mobile money</label></div>
            }
            @if (how() === 'online') {
              <app-payment-method-picker #pmp name="coins" [(method)]="method" [(gatewayId)]="gatewayId" [(phone)]="phone" />
              <button class="btn btn-primary" type="button" (click)="buy(p)" [disabled]="busy() || !pmp.valid()">{{ busy() ? 'Starting payment…' : 'Pay ' + w.currency + ' ' + (p.price | number: '1.2-2') }}</button>
            } @else {
              <div class="methods">
                @for (m of manual(); track m.id) {
                  <label class="mth" [class.on]="manualId() === m.id"><input type="radio" name="mm" [checked]="manualId() === m.id" (change)="manualId.set(m.id)" />
                    <strong>{{ m.name }}</strong><span class="small muted">{{ m.currency === rates()?.alt ? rates()!.alt + ' ' + (p.price * rates()!.rate | number: '1.2-2') : w.currency + ' ' + (p.price | number: '1.2-2') }}</span></label>
                }
              </div>
              <input class="input" [(ngModel)]="payerRef" placeholder="Payment reference / confirmation code (you can add it later)" maxlength="100" />
              <button class="btn btn-primary" type="button" (click)="buyManual(p)" [disabled]="busy() || !manualId()">Get payment details</button>
            }
          </div>
        }

        @if (placed(); as o) {
          <div class="card placed">
            <strong>Order {{ o.reference }} — waiting for your payment</strong>
            <p>{{ o.instructions }}</p>
            <div class="row wrap" style="gap:8px"><input class="input" [(ngModel)]="payerRef" placeholder="Paste the bank / EcoCash reference" style="width:280px" />
              <button class="btn btn-outline btn-sm" type="button" (click)="sendRef(o.reference)" [disabled]="!payerRef.trim()">Send reference</button>
              <button class="btn btn-ghost btn-sm" type="button" (click)="placed.set(null)">Close</button></div>
          </div>
        }

        @if (w.earned > 0 || w.cashouts.length) {
          <h3 class="sub">Cash out</h3>
          <div class="card cash">
            <p class="small muted" style="margin:0">Turn coins you earned (sales, tips, tickets) into money. Fee {{ w.settings.cashoutFeePercent }}%, minimum {{ w.settings.minCashoutCoins | number }} coins. The platform pays you within a few working days.</p>
            <div class="row wrap" style="gap:8px">
              <input class="input" type="number" [min]="w.settings.minCashoutCoins" [max]="w.earned" [(ngModel)]="coCoins" placeholder="Coins" style="width:140px" />
              <select class="select" [(ngModel)]="coMethod" style="width:auto"><option>EcoCash</option><option>OneMoney</option><option>InnBucks</option><option>Bank transfer</option><option>Cash</option></select>
              <input class="input" [(ngModel)]="coAccount" placeholder="Number or bank account" style="width:220px" maxlength="120" />
              <button class="btn btn-outline" type="button" (click)="cashout(w)" [disabled]="!coCoins || coCoins < w.settings.minCashoutCoins || coCoins > w.earned || !coAccount.trim()">Request {{ coCoins ? '≈ ' + net(w) : '' }}</button>
            </div>
            @for (c of w.cashouts; track c.id) {
              <div class="corow small"><span>{{ c.createdAt | date: 'd MMM' }} · {{ c.coins | number }} coins → {{ w.currency }} {{ c.amount }} to {{ c.method }} {{ c.account }}</span>
                <span class="badge" [class.success]="c.status === 'PAID'" [class.warning]="c.status === 'PENDING'" [class.danger]="c.status === 'REJECTED'">{{ c.status }}</span></div>
            }
          </div>
        }

        <h3 class="sub">History</h3>
        @if (!w.recent.length) { <p class="muted small">No coin activity yet.</p> }
        <div class="card pad-0">
          @for (t of w.recent; track t.id) {
            <div class="tx"><span class="amt" [class.plus]="t.amount > 0">{{ t.amount > 0 ? '+' : '' }}{{ t.amount | number }}</span>
              <div class="d"><strong>{{ label(t.kind) }}</strong><span class="small muted">{{ t.note }}</span></div>
              <span class="small faint">{{ t.createdAt | date: 'd MMM, HH:mm' }}</span></div>
          }
        </div>
        <p class="faint small" style="margin-top:14px">How coins work: 1 {{ w.currency }} = {{ w.coinsPerUnit }} coins. Spend bonus coins first, then bought coins. Only earned coins can be cashed out.</p>
      } @else { <div class="skeleton" style="height:300px"></div> }
    </div>
  `,
  styles: [`
    .balance { display: flex; align-items: center; gap: 24px; flex-wrap: wrap; margin-top: 18px; background: linear-gradient(135deg, var(--primary), var(--accent)); color: #fff; border: 0; }
    .big { display: flex; align-items: baseline; gap: 10px; flex: 1; min-width: 260px; } .big strong { font-size: 2.6rem; } .coin { font-size: 2rem; }
    .pots { display: flex; gap: 10px; } .pots div { display: flex; flex-direction: column; background: rgba(255,255,255,.16); padding: 8px 14px; border-radius: 12px; }
    .pots strong { font-size: 1.2rem; } .pots span { font-size: .72rem; opacity: .9; }
    .sub { margin: 22px 0 10px; }
    .packs { display: grid; grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); gap: 12px; }
    .pack { display: flex; flex-direction: column; align-items: center; gap: 6px; cursor: pointer; font: inherit; color: inherit; }
    .pack.on { border-color: var(--primary); box-shadow: 0 0 0 2px var(--primary); }
    .pname { font-size: 1rem; } .pcoins { font-size: 1.4rem; font-weight: 800; } .price { font-weight: 700; color: var(--primary); }
    .seg { display: flex; gap: 14px; flex-wrap: wrap; font-size: .9rem; }
    .methods { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 8px; }
    .mth { display: flex; flex-direction: column; gap: 2px; padding: 10px; border: 1px solid var(--border); border-radius: 10px; cursor: pointer; }
    .mth input { display: none; } .mth.on { border-color: var(--primary); box-shadow: 0 0 0 1px var(--primary); }
    .placed { margin-top: 12px; border-color: var(--warning); display: flex; flex-direction: column; gap: 8px; } .placed p { margin: 0; white-space: pre-wrap; }
    .pay { display: flex; flex-direction: column; gap: 12px; margin-top: 12px; max-width: 560px; }
    .cash { display: flex; flex-direction: column; gap: 10px; }
    .corow { display: flex; justify-content: space-between; gap: 8px; padding-top: 6px; border-top: 1px solid var(--border); }
    .tx { display: flex; align-items: center; gap: 12px; padding: 10px 14px; border-bottom: 1px solid var(--border); }
    .amt { width: 80px; font-weight: 800; color: var(--danger); text-align: right; } .amt.plus { color: var(--success); }
    .d { flex: 1; display: flex; flex-direction: column; }
  `],
})
export class WalletPage {
  private api = inject(CoinsApi);
  private toast = inject(ToastService);
  private router = inject(Router);
  protected readonly picker = viewChild<PaymentMethodPickerComponent>('pmp');
  protected readonly wallet = signal<Wallet | null>(null);
  protected readonly packs = signal<CoinPack[]>([]);
  protected readonly chosen = signal<CoinPack | null>(null);
  protected readonly busy = signal(false);
  protected readonly method = signal<PaymentMethod>('WEB');
  protected readonly gatewayId = signal<number | null>(null);
  protected readonly phone = signal('');
  protected coCoins: number | null = null;
  protected readonly how = signal<'online' | 'manual'>('online');
  protected readonly manual = signal<ManualMethod[]>([]);
  protected readonly manualId = signal<number | null>(null);
  protected readonly rates = signal<Rates | null>(null);
  protected readonly placed = signal<Order | null>(null);
  protected payerRef = '';
  protected coMethod = 'EcoCash';
  protected coAccount = '';
  protected readonly rate = computed(() => this.wallet()?.coinsPerUnit ?? 100);

  constructor() { this.load(); }

  private load() {
    this.api.wallet().subscribe(w => this.wallet.set(w));
    this.api.packs().subscribe({ next: p => { this.packs.set(p.packs); this.manual.set(p.manualMethods); this.rates.set(p.rates); }, error: () => {} });
  }

  protected value(coins: number) { const w = this.wallet(); return `${w?.currency ?? ''} ${(coins / this.rate()).toFixed(2)}`; }
  protected net(w: Wallet) { const c = this.coCoins ?? 0; return `${w.currency} ${((c - Math.round(c * w.settings.cashoutFeePercent / 100)) / w.coinsPerUnit).toFixed(2)}`; }
  protected label(k: string) { return TX_LABELS[k] ?? k; }

  protected buy(p: CoinPack) {
    this.busy.set(true);
    const picker = this.picker();
    this.api.buyPack(p.id, this.method(), this.method() === 'GATEWAY' ? this.gatewayId() : null, picker?.isMobile() ? this.phone().trim() : null).subscribe({
      next: order => {
        if (order.redirectUrl && order.status === 'PENDING') { window.location.href = order.redirectUrl; return; }
        this.busy.set(false);
        if (order.status === 'PAID') { this.toast.success('Coins added to your wallet'); this.chosen.set(null); this.load(); }
        else void this.router.navigate(['/checkout/return'], { queryParams: { reference: order.reference } });
      },
      error: () => this.busy.set(false),
    });
  }

  protected buyManual(p: CoinPack) {
    this.busy.set(true);
    this.api.buyManual(p.id, this.manualId()!, this.payerRef.trim()).subscribe({
      next: o => { this.busy.set(false); this.placed.set(o); this.chosen.set(null); this.toast.success('Order placed — follow the payment details'); },
      error: () => this.busy.set(false),
    });
  }

  protected sendRef(reference: string) {
    this.api.payerReference(reference, this.payerRef.trim()).subscribe(() => { this.toast.success('Thanks — we will confirm your payment soon'); this.payerRef = ''; });
  }

  protected cashout(w: Wallet) {
    this.api.cashout(this.coCoins!, this.coMethod, this.coAccount.trim()).subscribe(() => {
      this.toast.success('Cash-out requested — you will be notified when it is paid');
      this.coCoins = null; this.coAccount = '';
      this.load();
      void w;
    });
  }
}
