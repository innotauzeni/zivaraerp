import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ToastService } from '../../core/toast.service';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { StudentRequest, Tutor, TutorsApi } from '../../data/tutors.api';
import { UI } from '../../shared/ui';
import { MyJobsComponent } from './my-jobs.component';

/** Find a tutor: search tutors by subject, class, area and online/in person; send a request with your name, phone and reason. */
@Component({
  selector: 'app-tutors-page',
  imports: [FormsModule, DatePipe, RouterLink, MyJobsComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Extra lessons" title="Find a tutor" subtitle="Struggling with a subject? Ask a tutor for extra lessons, online or near you.">
        @if (auth.isLoggedIn()) { <a class="btn btn-outline" routerLink="/tutor"><app-icon name="briefcase" [size]="16" /> I'm a tutor</a> }
      </app-page-header>

      <div class="tabs" style="margin-bottom:14px">
        <button class="tab" type="button" [class.active]="view() === 'find'" (click)="view.set('find')"><app-icon name="search" [size]="15" /> Find a tutor</button>
        <button class="tab" type="button" [class.active]="view() === 'requests'" (click)="openRequests()"><app-icon name="hand-coins" [size]="15" /> Name your price</button>
      </div>

      @if (view() === 'requests') {
        @if (auth.isLoggedIn()) { <app-my-jobs /> } @else { <app-empty icon="log-in" title="Sign in to post a request" text="Post what you need and your price; tutors send you offers." /> <a class="btn btn-primary" routerLink="/login">Sign in</a> }
      } @else {
      <div class="card filters">
        <input class="input" [(ngModel)]="q" (keydown.enter)="search()" placeholder="Search name or topic…" />
        <input class="input" [(ngModel)]="subject" (keydown.enter)="search()" placeholder="Subject, e.g. Mathematics" />
        <select class="select" [(ngModel)]="classLevel" (ngModelChange)="search()"><option [ngValue]="null">Any class</option>
          @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select>
        <select class="select" [(ngModel)]="mode" (ngModelChange)="search()"><option value="">Online or in person</option><option value="ONLINE">Online</option><option value="IN_PERSON">In person</option></select>
        <input class="input" [(ngModel)]="location" (keydown.enter)="search()" placeholder="Area, e.g. Harare" />
        <button class="btn btn-primary" type="button" (click)="search()"><app-icon name="search" [size]="16" /> Search</button>
      </div>

      @if (auth.isLoggedIn() && mine().length) {
        <div class="card myreq">
          <strong>My requests</strong>
          @for (r of mine(); track r.id) {
            <div class="mr small"><span>{{ r.tutorName }} · {{ r.subject }} · {{ r.createdAt | date: 'd MMM' }}</span>
              <span class="badge" [class.success]="r.status === 'ACCEPTED'" [class.danger]="r.status === 'DECLINED'">{{ r.status === 'NEW' ? 'Waiting' : r.status === 'ACCEPTED' ? 'Accepted' : 'Declined' }}</span>
              @if (r.tutorPhone) { <a [href]="'tel:' + r.tutorPhone">{{ r.tutorPhone }}</a> }</div>
          }
        </div>
      }

      @if (tutors(); as list) {
        @if (!list.length) { <app-empty icon="search" title="No tutors found" text="Try another subject or area, or search for online tutors." /> }
        <div class="grid">
          @for (t of list; track t.userId) {
            <article class="card tutor">
              <div class="top">
                @if (t.avatarUrl) { <img class="av" [src]="t.avatarUrl" alt="" /> } @else { <span class="av">{{ t.name.charAt(0) }}</span> }
                <div class="who"><h3>{{ t.name }}</h3><span class="small muted">{{ t.headline }}</span></div>
              </div>
              <div class="chips">@for (s of t.subjects; track s) { <span class="badge primary">{{ s }}</span> }</div>
              @if (t.classLabels.length) { <span class="small muted">{{ t.classLabels.join(' · ') }}</span> }
              <div class="facts small">
                <span><app-icon name="globe" [size]="13" /> {{ t.mode === 'ONLINE' ? 'Online' : t.mode === 'IN_PERSON' ? 'In person' : 'Online & in person' }}</span>
                @if (t.location) { <span><app-icon name="house" [size]="13" /> {{ t.location }}</span> }
                @if (t.rateText) { <span><app-icon name="wallet" [size]="13" /> {{ t.rateText }}</span> }
                @if (t.experienceYears) { <span><app-icon name="award" [size]="13" /> {{ t.experienceYears }} yrs</span> }
                @if (t.acceptedTotal) { <span><app-icon name="users" [size]="13" /> {{ t.acceptedTotal }} students</span> }
              </div>
              @if (t.bio) { <p class="bio small">{{ t.bio }}</p> }
              <button class="btn btn-primary" type="button" (click)="openRequest(t)" [disabled]="t.userId === auth.user()?.id">Ask for lessons</button>
            </article>
          }
        </div>
      } @else { <div class="skeleton" style="height:260px"></div> }
      }
    </div>

    <app-modal [title]="'Ask ' + (target()?.name ?? '') + ' for lessons'" [open]="!!target()" (closed)="target.set(null)" [width]="520">
      @if (target(); as t) {
        @if (sent()) {
          <div class="stack" style="text-align:center">
            <span style="font-size:2.6rem">📨</span>
            <p><strong>Request sent.</strong> {{ t.name }} will see your request. When they accept, they will call or message you on <strong>{{ f.phone }}</strong> to arrange the lessons and the fee.</p>
            <button class="btn btn-primary" type="button" (click)="target.set(null)">Done</button>
          </div>
        } @else {
          <div class="stack">
            <div class="field"><label>Your name</label><input class="input" [(ngModel)]="f.name" maxlength="100" /></div>
            <div class="field"><label>Phone number (the tutor will contact you here)</label><input class="input" [(ngModel)]="f.phone" maxlength="20" placeholder="0771 234 567" inputmode="tel" /></div>
            <div class="grid-2">
              <div class="field"><label>Subject</label><select class="select" [(ngModel)]="f.subject">@for (s of t.subjects; track s) { <option [ngValue]="s">{{ s }}</option> }<option value="Other">Other</option></select></div>
              <div class="field"><label>Class</label><select class="select" [(ngModel)]="f.classLevel"><option [ngValue]="null">—</option>
                @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select></div>
            </div>
            <div class="field"><label>What do you need help with?</label><textarea class="textarea" rows="4" [(ngModel)]="f.reason" maxlength="2000" placeholder="e.g. My daughter finds algebra difficult and writes O Level in June."></textarea></div>
            <p class="faint small">Your phone number is only shown to the tutor once they accept your request. Lessons and fees are agreed directly with the tutor.</p>
            <div class="row"><span class="spacer"></span>
              <button class="btn btn-ghost" type="button" (click)="target.set(null)">Cancel</button>
              <button class="btn btn-primary" type="button" (click)="send(t)" [disabled]="busy() || !f.name.trim() || f.phone.trim().length < 7 || f.reason.trim().length < 10">Send request</button></div>
          </div>
        }
      }
    </app-modal>
  `,
  styles: [`
    .filters { display: grid; grid-template-columns: 1.2fr 1fr 1fr 1fr 1fr auto; gap: 8px; margin: 18px 0; }
    .myreq { display: flex; flex-direction: column; gap: 6px; margin-bottom: 16px; }
    .mr { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(290px, 1fr)); gap: 16px; }
    .tutor { display: flex; flex-direction: column; gap: 10px; }
    .top { display: flex; gap: 12px; align-items: center; }
    .av { width: 52px; height: 52px; border-radius: 50%; object-fit: cover; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); font-weight: 800; font-size: 1.3rem; flex-shrink: 0; }
    .who h3 { margin: 0; font-size: 1.02rem; }
    .chips { display: flex; gap: 4px; flex-wrap: wrap; }
    .facts { display: flex; flex-wrap: wrap; gap: 4px 12px; color: var(--text-muted); } .facts span { display: inline-flex; gap: 4px; align-items: center; }
    .bio { margin: 0; color: var(--text-muted); display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
    .tutor .btn { margin-top: auto; }
    @media (max-width: 900px) { .filters { grid-template-columns: 1fr 1fr; } }
  `],
})
export class TutorsPage {
  private api = inject(TutorsApi);
  private toast = inject(ToastService);
  protected readonly auth = inject(AuthService);
  protected readonly groups = CLASS_GROUPS;
  protected readonly tutors = signal<Tutor[] | null>(null);
  protected readonly mine = signal<StudentRequest[]>([]);
  protected readonly target = signal<Tutor | null>(null);
  protected readonly sent = signal(false);
  protected readonly busy = signal(false);
  protected readonly view = signal<'find' | 'requests'>('find');
  protected q = '';
  protected subject = '';
  protected classLevel: string | null = null;
  protected mode = '';
  protected location = '';
  protected f = { name: '', phone: '', subject: '', classLevel: null as string | null, reason: '' };

  constructor() {
    const qp = inject(ActivatedRoute).snapshot.queryParamMap;
    this.subject = qp.get('subject') ?? '';
    if (qp.get('tab') === 'requests') this.view.set('requests');
    this.search();
    if (this.auth.isLoggedIn()) this.api.myRequests().subscribe({ next: r => this.mine.set(r), error: () => {} });
  }

  protected openRequests() { this.view.set('requests'); }
  protected levelsIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected search() { this.api.search({ q: this.q, subject: this.subject, classLevel: this.classLevel, mode: this.mode, location: this.location }).subscribe(t => this.tutors.set(t)); }

  protected openRequest(t: Tutor) {
    const u = this.auth.user();
    this.f = { name: u?.fullName ?? '', phone: '', subject: t.subjects[0] ?? '', classLevel: this.classLevel, reason: '' };
    this.sent.set(false);
    this.target.set(t);
  }

  protected send(t: Tutor) {
    this.busy.set(true);
    this.api.request(t.userId, { name: this.f.name.trim(), phone: this.f.phone.trim(), subject: this.f.subject, classLevel: this.f.classLevel, reason: this.f.reason.trim() }).subscribe({
      next: () => { this.busy.set(false); this.sent.set(true); if (this.auth.isLoggedIn()) this.api.myRequests().subscribe(r => this.mine.set(r)); },
      error: () => this.busy.set(false),
    });
  }
}
