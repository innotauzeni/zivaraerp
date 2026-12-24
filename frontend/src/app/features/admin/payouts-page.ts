import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InstructorBalance, Payout } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CommerceApi } from '../../data/commerce.api';
import { formatMoney } from '../../shared/format';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-payouts-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Instructor payouts" subtitle="Pay instructors their available balance (EcoCash, bank…) and record it here." />

      <div class="grid grid-3">
        <app-stat-card label="Owed to instructors" [value]="money(owed())" icon="wallet" tone="var(--warning)" />
        <app-stat-card label="Paid out (all time)" [value]="money(paid())" icon="banknote" tone="var(--success)" />
        <app-stat-card label="Instructors earning" [value]="balances().length" icon="users" />
      </div>

      <div class="card pad-0">
        <div class="card-head" style="padding:20px 20px 0"><h2>Balances</h2></div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Instructor</th><th class="right">Lifetime</th><th class="right">Paid out</th><th class="right">Available</th><th></th></tr></thead>
            <tbody>
              @for (b of balances(); track b.instructorId) {
                <tr>
                  <td><div class="row"><span class="avatar">{{ b.fullName | initials }}</span>
                    <div class="stack-sm" style="gap:0"><strong>{{ b.fullName }}</strong><span class="faint small">{{ b.email }}</span></div></div></td>
                  <td class="right">{{ b.lifetimeNet | money }}</td>
                  <td class="right">{{ b.paidOut | money }}</td>
                  <td class="right strong" [class.neg]="b.availableBalance < 0">{{ b.availableBalance | money }}</td>
                  <td class="right"><button class="btn btn-primary btn-sm" [disabled]="b.availableBalance <= 0" (click)="open(b)">Pay out</button></td>
                </tr>
              } @empty { <tr><td colspan="5"><app-empty icon="wallet" title="No instructor earnings yet" /></td></tr> }
            </tbody>
          </table>
        </div>
      </div>

      <div class="card pad-0">
        <div class="card-head" style="padding:20px 20px 0"><h2>Payout history</h2></div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Date</th><th>Instructor</th><th>Reference</th><th>Note</th><th class="right">Amount</th></tr></thead>
            <tbody>
              @for (p of payouts(); track p.id) {
                <tr><td class="small">{{ p.createdAt | ago }}</td><td>{{ p.instructorName }}</td><td class="mono small">{{ p.reference || '—' }}</td>
                  <td class="small muted">{{ p.note || '' }}</td><td class="right strong">{{ p.amount | money: p.currency }}</td></tr>
              } @empty { <tr><td colspan="5" class="muted">No payouts yet.</td></tr> }
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <app-modal [title]="'Pay ' + (target()?.fullName ?? '')" [open]="!!target()" (closed)="target.set(null)" [width]="460">
      @if (target(); as t) {
        <form class="stack" (ngSubmit)="pay(t)">
          <div class="amount">{{ t.availableBalance | money }}</div>
          <p class="muted small">Send this amount to the instructor first, then record the transaction reference here.
            Their available earnings will be marked as paid.</p>
          <div class="field"><label for="ref">Transaction reference</label>
            <input id="ref" class="input" name="ref" [(ngModel)]="reference" placeholder="e.g. EcoCash MP240112.1234" maxlength="100" /></div>
          <div class="field"><label for="note">Note</label>
            <input id="note" class="input" name="note" [(ngModel)]="note" maxlength="255" placeholder="December payout" /></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="target.set(null)">Cancel</button>
            <button class="btn btn-primary" type="submit" [disabled]="busy()">Record payout</button>
          </div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .neg { color: var(--danger); }
    .amount { font-size: 2.2rem; font-weight: 800; letter-spacing: -.02em; text-align: center; }
  `],
})
export class PayoutsPage {
  private commerce = inject(CommerceApi);
  private toast = inject(ToastService);
  protected readonly balances = signal<InstructorBalance[]>([]);
  protected readonly payouts = signal<Payout[]>([]);
  protected readonly target = signal<InstructorBalance | null>(null);
  protected readonly busy = signal(false);
  protected readonly owed = computed(() => this.balances().reduce((s, b) => s + Math.max(0, b.availableBalance), 0));
  protected readonly paid = computed(() => this.payouts().reduce((s, p) => s + p.amount, 0));
  protected readonly money = (v: number) => formatMoney(v);
  protected reference = '';
  protected note = '';

  constructor() { this.load(); }

  protected open(b: InstructorBalance) {
    this.reference = '';
    this.note = '';
    this.target.set(b);
  }

  protected pay(b: InstructorBalance) {
    this.busy.set(true);
    this.commerce.createPayout({ instructorId: b.instructorId, reference: this.reference || null, note: this.note || null }).subscribe({
      next: p => {
        this.busy.set(false);
        this.target.set(null);
        this.toast.success(`Recorded ${formatMoney(p.amount)} payout to ${p.instructorName}`);
        this.load();
      },
      error: () => this.busy.set(false),
    });
  }

  private load() {
    this.commerce.balances().subscribe(b => this.balances.set(b));
    this.commerce.payouts().subscribe(p => this.payouts.set(p));
  }
}
