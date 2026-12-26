import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ToastService } from '../../core/toast.service';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { MyTutoring, TutorPackage, TutorRequest, TutorsApi } from '../../data/tutors.api';
import { UI } from '../../shared/ui';
import { JobBoardComponent } from './job-board.component';
import { ActivatedRoute } from '@angular/router';

/** My tutoring: advertise extra lessons, buy acceptance credits with coins, and accept students (their phone appears once accepted). */
@Component({
  selector: 'app-tutor-dashboard-page',
  imports: [FormsModule, DatePipe, RouterLink, JobBoardComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Extra lessons" title="My tutoring" subtitle="Advertise your extra lessons. Students and parents send requests; accept the ones you want and arrange lessons directly.">
        @if (data()?.profile) { <a class="btn btn-outline" [routerLink]="['/tutors']" [queryParams]="{ subject: data()!.profile!.subjects[0] }"><app-icon name="eye" [size]="16" /> See my listing</a> }
      </app-page-header>
      @if (data(); as d) {
        <div class="grid grid-4 stats">
          <app-stat-card label="Acceptance credits" [value]="d.credits" icon="ticket-percent" [hint]="'1 credit = 1 student'" />
          <app-stat-card label="New requests" [value]="d.newRequests" icon="inbox" />
          <app-stat-card label="Students accepted" [value]="d.profile?.acceptedTotal ?? 0" icon="users" />
          <app-stat-card label="Coins" [value]="d.coinBalance" icon="coins" />
        </div>

        <div class="tabs" style="margin:16px 0 12px">
          <button class="tab" [class.active]="tab() === 'board'" (click)="tab.set('board')"><app-icon name="hand-coins" [size]="15" /> Requests board</button>
          <button class="tab" [class.active]="tab() === 'requests'" (click)="tab.set('requests')">Sent to me @if (d.newRequests) { <span class="dotn">{{ d.newRequests }}</span> }</button>
          <button class="tab" [class.active]="tab() === 'profile'" (click)="tab.set('profile')">My listing</button>
          <button class="tab" [class.active]="tab() === 'credits'" (click)="tab.set('credits')">Buy credits</button>
        </div>

        @switch (tab()) {
          @case ('board') {
            @if (!d.profile) { <app-empty icon="briefcase" title="Create your listing first" text="Then you can make offers on learners' requests." /> } @else { <app-job-board /> }
          }
          @case ('requests') {
            @if (!d.profile) { <app-empty icon="briefcase" title="Create your listing first" text="Tell students what you teach, then requests will come in." /> }
            @else if (!d.requests.length) { <app-empty icon="inbox" title="No requests yet" text="Share your listing; requests from students and parents appear here." /> }
            @for (r of d.requests; track r.id) {
              <div class="card req" [class.new]="r.status === 'NEW'">
                <div class="d">
                  <div class="row" style="gap:8px"><strong>{{ r.name }}</strong><span class="badge" [class.success]="r.status === 'ACCEPTED'" [class.info]="r.status === 'NEW'">{{ label(r.status) }}</span>
                    <span class="small faint">{{ r.createdAt | date: 'd MMM, HH:mm' }}</span></div>
                  <span class="small muted">{{ r.subject }}{{ r.classLabel ? ' · ' + r.classLabel : '' }}</span>
                  <p>{{ r.reason }}</p>
                  <span class="contact">@if (r.contactVisible) { <a [href]="'tel:' + r.phone"><app-icon name="smartphone" [size]="14" /> {{ r.phone }}</a> @if (r.email) { · <a [href]="'mailto:' + r.email">{{ r.email }}</a> }
                    · <a [href]="'https://wa.me/' + wa(r.phone)" target="_blank" rel="noopener">WhatsApp</a> } @else { <span class="faint">Phone: {{ r.phone }} (shown when you accept)</span> }</span>
                </div>
                @if (r.status === 'NEW') {
                  <div class="acts">
                    <button class="btn btn-primary btn-sm" type="button" (click)="accept(r)">Accept (1 credit)</button>
                    <button class="btn btn-ghost btn-sm" type="button" (click)="decline(r)">Decline</button>
                  </div>
                }
              </div>
            }
          }
          @case ('profile') {
            <section class="card stack">
              <div class="field"><label>Headline</label><input class="input" [(ngModel)]="p.headline" maxlength="150" placeholder="e.g. O Level Maths & Physics tutor with 8 years' experience" /></div>
              <div class="grid-2">
                <div class="field"><label>Subjects <span class="faint">(comma-separated)</span></label><input class="input" [(ngModel)]="p.subjects" maxlength="500" placeholder="Mathematics, Physics" /></div>
                <div class="field"><label>Where</label><select class="select" [(ngModel)]="p.mode"><option value="BOTH">Online and in person</option><option value="ONLINE">Online only</option><option value="IN_PERSON">In person only</option></select></div>
                <div class="field"><label>Area</label><input class="input" [(ngModel)]="p.location" maxlength="120" placeholder="e.g. Harare, Borrowdale" /></div>
                <div class="field"><label>Fee</label><input class="input" [(ngModel)]="p.rateText" maxlength="80" placeholder="e.g. $5 per hour, ZWG 130 per lesson" /></div>
                <div class="field"><label>Years of experience</label><input class="input" type="number" min="0" max="60" [(ngModel)]="p.experienceYears" /></div>
                <div class="field"><label>Qualifications</label><input class="input" [(ngModel)]="p.qualifications" maxlength="500" placeholder="e.g. BSc Ed Mathematics (UZ)" /></div>
              </div>
              <div class="field"><label>Classes you teach</label>
                <div class="levels">@for (c of levels; track c.id) { <label class="chip" [class.active]="p.classes.includes(c.id)"><input type="checkbox" hidden [checked]="p.classes.includes(c.id)" (change)="toggleLevel(c.id)" />{{ c.label }}</label> }</div></div>
              <div class="field"><label>About you</label><textarea class="textarea" rows="5" [(ngModel)]="p.bio" maxlength="4000" placeholder="How you teach, results, availability…"></textarea></div>
              <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="p.active" /> Show my listing (taking new students)</label>
              <div><button class="btn btn-primary" type="button" (click)="save()" [disabled]="!p.headline.trim() || !p.subjects.trim()">Save listing</button></div>
            </section>
          }
          @case ('credits') {
            <p class="muted small">Credits let you accept students. Pay once with coins; each accepted student uses one credit. The lesson fee you agree with the student is yours.</p>
            <div class="packs">
              @for (k of d.packages; track k.id) {
                <div class="card pack">
                  <strong>{{ k.name }}</strong>
                  <span class="big">{{ k.acceptances }} <small>students</small></span>
                  <span class="price">🪙 {{ k.coins }} coins</span>
                  <button class="btn btn-primary btn-sm" type="button" (click)="buy(k)" [disabled]="d.coinBalance < k.coins">Buy</button>
                  @if (d.coinBalance < k.coins) { <a class="small" routerLink="/wallet">Top up coins</a> }
                </div>
              }
            </div>
          }
        }
      } @else { <div class="skeleton" style="height:300px"></div> }
    </div>
  `,
  styles: [`
    .stats { margin-top: 18px; }
    .dotn { margin-left: 4px; font-size: .68rem; background: #ef4444; color: #fff; border-radius: 999px; padding: 0 6px; }
    .req { display: flex; gap: 14px; align-items: flex-start; margin-bottom: 10px; flex-wrap: wrap; }
    .req.new { border-left: 4px solid var(--primary); }
    .d { flex: 1; min-width: 260px; display: flex; flex-direction: column; gap: 4px; } .d p { margin: 4px 0; white-space: pre-wrap; }
    .contact a { font-weight: 600; }
    .acts { display: flex; flex-direction: column; gap: 6px; }
    .levels { display: flex; flex-wrap: wrap; gap: 6px; } .levels .chip { height: 30px; font-size: .8rem; }
    .packs { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 12px; margin-top: 10px; }
    .pack { display: flex; flex-direction: column; align-items: center; gap: 8px; text-align: center; }
    .big { font-size: 2rem; font-weight: 800; } .big small { font-size: .8rem; font-weight: 500; color: var(--text-muted); }
    .price { font-weight: 700; color: var(--primary); }
  `],
})
export class TutorDashboardPage {
  private api = inject(TutorsApi);
  private toast = inject(ToastService);
  protected readonly levels = CLASS_LEVELS;
  protected readonly groups = CLASS_GROUPS;
  protected readonly data = signal<MyTutoring | null>(null);
  protected readonly tab = signal<'board' | 'requests' | 'profile' | 'credits'>(inject(ActivatedRoute).snapshot.queryParamMap.get('tab') === 'board' ? 'board' : 'requests');
  protected p = { headline: '', subjects: '', mode: 'BOTH', location: '', rateText: '', experienceYears: null as number | null, qualifications: '', bio: '', classes: [] as string[], active: true };

  constructor() { this.load(); }

  private load() {
    this.api.mine().subscribe(d => {
      this.data.set(d);
      const t = d.profile;
      if (t) this.p = { headline: t.headline, subjects: t.subjects.join(', '), mode: t.mode, location: t.location ?? '', rateText: t.rateText ?? '', experienceYears: t.experienceYears,
        qualifications: t.qualifications ?? '', bio: t.bio ?? '', classes: [...t.classLevels], active: t.active };
      else this.tab.set('profile');
    });
  }

  protected label(s: string) { return s === 'NEW' ? 'New' : s === 'ACCEPTED' ? 'Accepted' : 'Declined'; }
  protected wa(phone: string) { const d = phone.replace(/\D/g, ''); return d.startsWith('0') ? '263' + d.slice(1) : d; }
  protected toggleLevel(id: string) { this.p.classes = this.p.classes.includes(id) ? this.p.classes.filter(x => x !== id) : [...this.p.classes, id]; }

  protected save() {
    this.api.saveProfile({ ...this.p, classLevels: this.p.classes.join(','), classes: undefined }).subscribe(() => { this.toast.success('Listing saved — students can find you now'); this.load(); });
  }

  protected buy(k: TutorPackage) {
    if (!confirm(`Buy ${k.name}: accept ${k.acceptances} students for ${k.coins} coins?`)) return;
    this.api.buyPackage(k.id).subscribe(d => { this.data.set(d); this.toast.success(`You now have ${d.credits} credits`); this.tab.set('requests'); });
  }

  protected accept(r: TutorRequest) {
    if ((this.data()?.credits ?? 0) < 1) { this.toast.info('You have no credits left — buy a package first.'); this.tab.set('credits'); return; }
    this.api.accept(r.id).subscribe(() => { this.toast.success(`Accepted — call ${r.name} to arrange the lessons`); this.load(); });
  }
  protected decline(r: TutorRequest) { if (confirm(`Decline ${r.name}'s request?`)) this.api.decline(r.id).subscribe(() => this.load()); }
}
