import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth.service';
import { ToastService } from '../../core/toast.service';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { JobOffer, MyJob, TutorsApi } from '../../data/tutors.api';
import { UI } from '../../shared/ui';

/** Learner side of "name your price": post what you need and what you'll pay, compare tutors' offers, pick one. */
@Component({
  selector: 'app-my-jobs',
  imports: [FormsModule, DatePipe, DecimalPipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="layout">
      <section class="card stack post">
        <h3><app-icon name="hand-coins" [size]="18" /> Name your price</h3>
        <p class="muted small">Say what you need help with and what you can pay per lesson. Tutors reply with offers — at your price or their own. You choose who teaches you.</p>
        <div class="grid-2">
          <div class="field"><label for="js">Subject</label><input id="js" class="input" [(ngModel)]="f.subject" maxlength="120" placeholder="e.g. Mathematics" /></div>
          <div class="field"><label for="jc">Class</label>
            <select id="jc" class="select" [(ngModel)]="f.classLevel"><option [ngValue]="null">Not specified</option>
              @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select></div>
        </div>
        <div class="field"><label for="jd">What do you need?</label><textarea id="jd" class="textarea" rows="3" [(ngModel)]="f.details" maxlength="2000" placeholder="e.g. I struggle with algebra and quadratic equations. Exams in November."></textarea></div>
        <div class="grid-2">
          <div class="field"><label for="jp">Your price per lesson</label>
            <div class="price-in"><select class="select" [(ngModel)]="f.currency" aria-label="Currency"><option>USD</option><option>ZWG</option></select>
              <input id="jp" class="input" type="number" min="0.5" step="0.5" [(ngModel)]="f.offeredPrice" /></div></div>
          <div class="field"><label for="jw">Lessons per week</label><input id="jw" class="input" type="number" min="1" max="14" [(ngModel)]="f.lessonsPerWeek" /></div>
          <div class="field"><label for="jm">Where</label><select id="jm" class="select" [(ngModel)]="f.mode"><option value="BOTH">Online or in person</option><option value="ONLINE">Online</option><option value="IN_PERSON">In person</option></select></div>
          <div class="field"><label for="jl">Area</label><input id="jl" class="input" [(ngModel)]="f.location" maxlength="120" placeholder="e.g. Harare, Avondale" /></div>
          <div class="field"><label for="jn">Your name</label><input id="jn" class="input" [(ngModel)]="f.name" maxlength="100" /></div>
          <div class="field"><label for="jt">Phone</label><input id="jt" class="input" [(ngModel)]="f.phone" maxlength="20" placeholder="07…" /></div>
        </div>
        <p class="faint small">Your phone number is only shown to the tutor you choose.</p>
        <div><button class="btn btn-primary" type="button" (click)="post()" [disabled]="busy() || !valid()"><app-icon name="send" [size]="16" /> Post request</button></div>
      </section>

      <section class="stack">
        <h3>My requests</h3>
        @for (j of jobs(); track j.id) {
          <div class="card job" [class.open]="j.status === 'OPEN'">
            <div class="row-between">
              <div><strong>{{ j.subject }}</strong>{{ j.classLabel ? ' · ' + j.classLabel : '' }}
                <div class="small muted">{{ j.currency }} {{ j.offeredPrice | number: '1.2-2' }} per lesson · posted {{ j.createdAt | date: 'd MMM' }}</div></div>
              <span class="badge" [class.success]="j.status === 'ASSIGNED'" [class.info]="j.status === 'OPEN'">{{ statusLabel(j) }}</span>
            </div>
            @for (o of j.offers; track o.id) {
              <div class="offer" [class.won]="o.status === 'ACCEPTED'">
                @if (o.avatarUrl) { <img class="av" [src]="o.avatarUrl" alt="" /> } @else { <span class="av">{{ o.tutorName.charAt(0) }}</span> }
                <div class="grow">
                  <strong>{{ o.tutorName }}</strong> <span class="faint small">{{ o.acceptedTotal }} students{{ o.experienceYears ? ' · ' + o.experienceYears + ' yrs' : '' }}</span>
                  <div class="small muted">{{ o.headline }}</div>
                  @if (o.message) { <div class="small">“{{ o.message }}”</div> }
                  @if (o.tutorPhone) { <div class="small"><a [href]="'tel:' + o.tutorPhone"><app-icon name="smartphone" [size]="13" /> {{ o.tutorPhone }}</a> · <a [href]="'https://wa.me/' + wa(o.tutorPhone)" target="_blank" rel="noopener">WhatsApp</a></div> }
                </div>
                <div class="pr">
                  <strong [class.cheaper]="o.price < j.offeredPrice" [class.dearer]="o.price > j.offeredPrice">{{ j.currency }} {{ o.price | number: '1.2-2' }}</strong>
                  @if (j.status === 'OPEN' && o.status === 'PENDING') { <button class="btn btn-primary btn-sm" type="button" (click)="accept(j, o)">Choose</button> }
                  @if (o.status === 'ACCEPTED') { <span class="badge success">Your tutor</span> }
                </div>
              </div>
            } @empty {
              @if (j.status === 'OPEN') { <p class="faint small">Waiting for offers — tutors who teach {{ j.subject }} have been told.</p> }
            }
            @if (j.status === 'OPEN') { <div><button class="btn btn-ghost btn-sm" type="button" (click)="cancel(j)">Cancel request</button></div> }
          </div>
        } @empty { <p class="muted small">No requests yet.</p> }
      </section>
    </div>
  `,
  styles: [`
    .layout { display: grid; grid-template-columns: minmax(300px, 1fr) minmax(300px, 1.2fr); gap: 16px; align-items: start; }
    .stack { display: grid; gap: 12px; }
    h3 { margin: 0; font-size: 1.05rem; display: flex; gap: 6px; align-items: center; }
    .grid-2 { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .price-in { display: grid; grid-template-columns: 90px 1fr; gap: 6px; }
    .job { display: grid; gap: 10px; } .job.open { border-left: 3px solid var(--primary); }
    .row-between { display: flex; justify-content: space-between; gap: 8px; align-items: flex-start; }
    .offer { display: flex; gap: 10px; align-items: center; padding: 10px; border: 1px solid var(--border); border-radius: 10px; }
    .offer.won { border-color: var(--success, #16a34a); background: color-mix(in srgb, var(--success, #16a34a) 8%, transparent); }
    .av { width: 40px; height: 40px; border-radius: 50%; object-fit: cover; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); font-weight: 800; flex-shrink: 0; }
    .grow { flex: 1; min-width: 0; }
    .pr { display: grid; justify-items: end; gap: 4px; }
    .cheaper { color: var(--success, #16a34a); } .dearer { color: var(--warning, #b45309); }
    @media (max-width: 900px) { .layout { grid-template-columns: 1fr; } }
  `],
})
export class MyJobsComponent {
  private api = inject(TutorsApi);
  private toast = inject(ToastService);
  private auth = inject(AuthService);
  protected readonly groups = CLASS_GROUPS;
  protected readonly jobs = signal<MyJob[]>([]);
  protected readonly busy = signal(false);
  protected f = this.empty();

  constructor() { this.load(); }

  private empty() {
    return { name: this.auth.user()?.fullName ?? '', phone: '', subject: '', classLevel: null as string | null, details: '',
      mode: 'BOTH', location: '', offeredPrice: 5 as number | null, currency: 'USD', lessonsPerWeek: 2 as number | null };
  }

  private load() { this.api.myJobs().subscribe(j => this.jobs.set(j)); }
  protected levelsIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected valid() { return this.f.subject.trim() && this.f.details.trim().length >= 10 && (this.f.offeredPrice ?? 0) >= 0.5 && this.f.name.trim() && this.f.phone.trim().length >= 7; }
  protected wa(phone: string) { const d = phone.replace(/\D/g, ''); return d.startsWith('0') ? '263' + d.slice(1) : d; }
  protected statusLabel(j: MyJob) {
    return j.status === 'OPEN' ? (j.offers.length ? j.offers.length + (j.offers.length === 1 ? ' offer' : ' offers') : 'Open') : j.status === 'ASSIGNED' ? 'Tutor chosen' : j.status === 'CANCELLED' ? 'Cancelled' : 'Expired';
  }

  protected post() {
    this.busy.set(true);
    this.api.postJob({ ...this.f, subject: this.f.subject.trim(), details: this.f.details.trim(), name: this.f.name.trim(), phone: this.f.phone.trim() }).subscribe({
      next: () => { this.busy.set(false); this.toast.success('Request posted — tutors will send you offers'); this.f = this.empty(); this.load(); },
      error: () => this.busy.set(false),
    });
  }

  protected accept(j: MyJob, o: JobOffer) {
    if (!confirm(`Choose ${o.tutorName} at ${j.currency} ${o.price.toFixed(2)} per lesson? Their phone number will be shown so you can arrange lessons.`)) return;
    this.api.acceptOffer(j.id, o.id).subscribe({
      next: () => { this.toast.success(`${o.tutorName} is your tutor — they will call you`); this.load(); },
      error: () => this.load(),
    });
  }

  protected cancel(j: MyJob) { if (confirm('Cancel this request?')) this.api.cancelJob(j.id).subscribe(() => this.load()); }
}
