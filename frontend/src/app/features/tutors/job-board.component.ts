import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ToastService } from '../../core/toast.service';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { Board, BoardJob, MyOffer, TutorsApi } from '../../data/tutors.api';
import { UI } from '../../shared/ui';

/** Tutor side of "name your price": open requests from learners; make an offer, pay a coin commission only when chosen. */
@Component({
  selector: 'app-job-board',
  imports: [FormsModule, DatePipe, DecimalPipe, RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (board(); as b) {
      <div class="card how small">
        <app-icon name="info" [size]="16" />
        <span>Learners post what they need and what they'll pay per lesson. Offer their price or your own. If they choose you, <strong>{{ b.commissionPercent }}% of one lesson's price</strong>
          (at least {{ b.commissionMinCoins }} coins) is taken from your wallet and you get their phone number. Nothing is taken if they choose someone else.
          You have <strong>{{ b.coinBalance | number }} coins</strong>. <a routerLink="/wallet">Top up</a></span>
      </div>
      <div class="filters">
        <input class="input" [(ngModel)]="subject" (keydown.enter)="load()" placeholder="Subject" aria-label="Filter by subject" />
        <select class="select" [(ngModel)]="classLevel" (ngModelChange)="load()" aria-label="Filter by class"><option [ngValue]="null">Any class</option>
          @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select>
        <button class="btn btn-outline" type="button" (click)="load()"><app-icon name="search" [size]="16" /> Filter</button>
      </div>

      <div class="cols">
        <section class="stack">
          <h3>Open requests ({{ b.jobs.length }})</h3>
          @for (j of b.jobs; track j.id) {
            <div class="card job">
              <div class="row-between">
                <div><strong>{{ j.subject }}</strong>{{ j.classLabel ? ' · ' + j.classLabel : '' }}
                  <div class="small muted">{{ j.learnerFirstName }} · {{ modeLabel(j.mode) }}{{ j.location ? ' · ' + j.location : '' }}{{ j.lessonsPerWeek ? ' · ' + j.lessonsPerWeek + '/week' : '' }}</div></div>
                <div class="pr"><strong>{{ j.currency }} {{ j.offeredPrice | number: '1.2-2' }}</strong><span class="faint small">per lesson</span></div>
              </div>
              <p class="small">{{ j.details }}</p>
              <div class="small faint">{{ j.offerCount }} {{ j.offerCount === 1 ? 'offer' : 'offers' }} · closes {{ j.expiresAt | date: 'd MMM' }}</div>
              @if (editing() === j.id) {
                <div class="offer-form">
                  <div class="field"><label [for]="'op' + j.id">Your price ({{ j.currency }})</label><input [id]="'op' + j.id" class="input" type="number" min="0.5" step="0.5" [(ngModel)]="price" /></div>
                  <div class="field grow"><label [for]="'om' + j.id">Message</label><input [id]="'om' + j.id" class="input" [(ngModel)]="message" maxlength="500" placeholder="e.g. I teach this syllabus; free first lesson." /></div>
                  <div class="acts">
                    <span class="faint small">Commission if chosen: {{ commission(j, price) }} coins</span>
                    <button class="btn btn-ghost btn-sm" type="button" (click)="editing.set(null)">Cancel</button>
                    <button class="btn btn-primary btn-sm" type="button" (click)="send(j)" [disabled]="!price || price < 0.5">{{ j.myOffer ? 'Update offer' : 'Send offer' }}</button>
                  </div>
                </div>
              } @else if (j.myOffer) {
                <div class="mine small">Your offer: <strong>{{ j.currency }} {{ j.myOffer.price | number: '1.2-2' }}</strong>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="open(j)">Change</button>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="withdraw(j.myOffer)">Withdraw</button></div>
              } @else {
                <div class="acts">
                  <button class="btn btn-primary btn-sm" type="button" (click)="quick(j)">Offer {{ j.currency }} {{ j.offeredPrice | number: '1.2-2' }}</button>
                  <button class="btn btn-outline btn-sm" type="button" (click)="open(j)">Offer my price</button>
                </div>
              }
            </div>
          } @empty { <app-empty icon="inbox" title="No open requests" text="New requests in your subjects will be sent to you as notifications." /> }
        </section>

        <section class="stack">
          <h3>My offers</h3>
          @for (o of b.myOffers; track o.id) {
            <div class="card mo" [class.won]="o.status === 'ACCEPTED'">
              <div class="row-between"><strong>{{ o.subject }}</strong><span class="badge" [class.success]="o.status === 'ACCEPTED'" [class.info]="o.status === 'PENDING'">{{ offerLabel(o.status) }}</span></div>
              <div class="small muted">{{ o.learnerName }} · {{ o.currency }} {{ o.price | number: '1.2-2' }} · {{ o.createdAt | date: 'd MMM' }}</div>
              @if (o.learnerPhone) {
                <div class="small"><a [href]="'tel:' + o.learnerPhone"><app-icon name="smartphone" [size]="13" /> {{ o.learnerPhone }}</a> · <a [href]="'https://wa.me/' + wa(o.learnerPhone)" target="_blank" rel="noopener">WhatsApp</a>
                  <span class="faint"> · {{ o.commissionCoins }} coins commission</span></div>
              }
            </div>
          } @empty { <p class="muted small">You haven't made any offers yet.</p> }
        </section>
      </div>
    }
  `,
  styles: [`
    .how { display: flex; gap: 8px; align-items: flex-start; margin-bottom: 12px; }
    .filters { display: flex; gap: 8px; margin-bottom: 12px; flex-wrap: wrap; } .filters .input, .filters .select { max-width: 240px; }
    .cols { display: grid; grid-template-columns: 1.5fr 1fr; gap: 16px; align-items: start; }
    .stack { display: grid; gap: 10px; }
    h3 { margin: 0; font-size: 1.02rem; }
    .job { display: grid; gap: 6px; } .job p { margin: 0; }
    .row-between { display: flex; justify-content: space-between; gap: 8px; align-items: flex-start; }
    .pr { display: grid; justify-items: end; } .pr strong { color: var(--primary); font-size: 1.05rem; }
    .acts { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
    .offer-form { display: flex; gap: 8px; align-items: flex-end; flex-wrap: wrap; } .offer-form .field:first-child { width: 130px; } .grow { flex: 1; min-width: 180px; }
    .mine { display: flex; gap: 6px; align-items: center; }
    .mo { display: grid; gap: 4px; } .mo.won { border-left: 3px solid var(--success, #16a34a); }
    @media (max-width: 900px) { .cols { grid-template-columns: 1fr; } }
  `],
})
export class JobBoardComponent {
  private api = inject(TutorsApi);
  private toast = inject(ToastService);
  protected readonly groups = CLASS_GROUPS;
  protected readonly board = signal<Board | null>(null);
  protected readonly editing = signal<number | null>(null);
  protected subject = '';
  protected classLevel: string | null = null;
  protected price: number | null = null;
  protected message = '';

  constructor() { this.load(); }

  protected load() { this.api.board({ subject: this.subject, classLevel: this.classLevel }).subscribe(b => this.board.set(b)); }
  protected levelsIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected modeLabel(m: string) { return m === 'ONLINE' ? 'Online' : m === 'IN_PERSON' ? 'In person' : 'Online or in person'; }
  protected offerLabel(s: string) { return s === 'PENDING' ? 'Waiting' : s === 'ACCEPTED' ? 'Chosen' : s === 'REJECTED' ? 'Not chosen' : 'Withdrawn'; }
  protected wa(phone: string) { const d = phone.replace(/\D/g, ''); return d.startsWith('0') ? '263' + d.slice(1) : d; }

  /** Same formula as the server: the owner's % of one lesson in coins (ZWG converted at the current rate), never below the minimum. */
  protected commission(j: BoardJob, price: number | null) {
    const b = this.board()!;
    if (!price) return j.commissionAtOfferedPrice;
    const usd = j.currency === 'ZWG' && b.zwgRate > 0 ? price / b.zwgRate : price;
    return Math.max(Math.ceil(usd * b.commissionPercent * b.coinsPerUnit / 100), b.commissionMinCoins);
  }

  protected open(j: BoardJob) { this.price = j.myOffer?.price ?? j.offeredPrice; this.message = j.myOffer?.message ?? ''; this.editing.set(j.id); }
  protected quick(j: BoardJob) { this.price = j.offeredPrice; this.message = ''; this.send(j); }

  protected send(j: BoardJob) {
    this.api.offer(j.id, { price: Number(this.price), message: this.message.trim() }).subscribe(b => {
      this.board.set(b);
      this.editing.set(null);
      this.toast.success('Offer sent — you\'ll be notified if the learner chooses you');
    });
  }

  protected withdraw(o: MyOffer) { if (confirm('Withdraw your offer?')) this.api.withdraw(o.id).subscribe(b => this.board.set(b)); }
}
