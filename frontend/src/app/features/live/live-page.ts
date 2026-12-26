import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Course } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { LiveApi, LiveAttendee, LiveSession } from '../../data/live.api';
import { UI } from '../../shared/ui';
import { LiveRoomComponent } from './live-room.component';

/** Live classes: teachers schedule and start them; learners join from here or from the notification. */
@Component({
  selector: 'app-live-page',
  imports: [FormsModule, DatePipe, LiveRoomComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (inRoom(); as s) {
      <div class="page roompage"><app-live-room [session]="s" (left)="leaveRoom()" /></div>
    } @else {
      <div class="page">
        <app-page-header eyebrow="Learning" title="Live classes" subtitle="Teach and learn together on a shared whiteboard, with voice, chat and questions.">
          @if (canHost) { <button class="btn btn-primary" type="button" (click)="openForm()"><app-icon name="plus" [size]="16" /> Schedule a class</button> }
        </app-page-header>
        @if (sessions(); as list) {
          @if (!list.length) { <app-empty icon="radio" title="No live classes yet" [text]="canHost ? 'Schedule one for a course: enrolled learners are notified.' : 'When your teachers schedule live classes they appear here.'" /> }
          @for (group of groups(); track group.label) {
            @if (group.items.length) {
              <h3 class="sub">{{ group.label }}</h3>
              <div class="list">
                @for (s of group.items; track s.id) {
                  <article class="card item">
                    <div class="when" [class.now]="s.status === 'LIVE'">
                      @if (s.status === 'LIVE') { <span class="pulse"></span><strong>LIVE</strong> }
                      @else if (s.scheduledAt) { <strong>{{ s.scheduledAt | date: 'd' }}</strong><span>{{ s.scheduledAt | date: 'MMM' }}</span> }
                      @else { <app-icon name="radio" [size]="20" /> }
                    </div>
                    <div class="body">
                      <strong>{{ s.title }}</strong>
                      <span class="small muted">{{ s.courseTitle || 'Open class' }} · {{ s.hostName }}{{ s.scheduledAt ? ' · ' + (s.scheduledAt | date: 'EEE d MMM, HH:mm') : '' }}{{ s.durationMinutes ? ' · ' + s.durationMinutes + ' min' : '' }}</span>
                      @if (s.status === 'LIVE') { <span class="small ok">{{ s.online }} in the class now</span> }
                      @if (s.status === 'ENDED') { <span class="small muted">{{ s.attended }} attended</span> }
                    </div>
                    @if (s.priceCoins > 0 && !s.isHost) { <span class="badge warning">{{ s.priceCoins }} coins</span> }
                    <div class="acts">
                      @if (s.isHost) {
                        @if (s.status !== 'ENDED') { <button class="btn btn-primary btn-sm" type="button" (click)="startAndJoin(s)"><app-icon name="radio" [size]="14" /> {{ s.status === 'LIVE' ? 'Rejoin' : 'Start class' }}</button> }
                        <button class="btn btn-ghost btn-sm" type="button" (click)="showAttendance(s)"><app-icon name="users" [size]="14" /> Register</button>
                        @if (s.status !== 'LIVE') { <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="remove(s)" aria-label="Delete"><app-icon name="trash-2" [size]="14" /></button> }
                      } @else if (s.status === 'LIVE') {
                        @if (s.priceCoins > 0 && !s.hasTicket) { <button class="btn btn-primary btn-sm" type="button" (click)="buy(s)">Buy ticket</button> }
                        @else { <button class="btn btn-primary btn-sm" type="button" (click)="join(s)">Join now</button> }
                      } @else if (s.status === 'SCHEDULED') {
                        @if (s.priceCoins > 0 && !s.hasTicket) { <button class="btn btn-outline btn-sm" type="button" (click)="buy(s)">Buy ticket</button> }
                        @else { <button class="btn btn-outline btn-sm" type="button" (click)="join(s)" title="You can wait in the class until the teacher starts">Enter early</button> }
                      }
                    </div>
                  </article>
                }
              </div>
            }
          }
          <p class="faint small tip">Voice and video connect people directly (WebRTC). On school networks that block this, the whiteboard, chat and Q&amp;A still work.</p>
        } @else { <div class="skeleton" style="height:240px"></div> }
      </div>
    }

    <app-modal title="Schedule a live class" [open]="formOpen()" (closed)="formOpen.set(false)" [width]="560">
      @if (formOpen()) {
        <div class="stack">
          <div class="field"><label for="t">Title</label><input id="t" class="input" [(ngModel)]="f.title" maxlength="200" placeholder="e.g. Form 3 Chemistry: balancing equations" /></div>
          <div class="field"><label for="c">Course <span class="faint">(learners enrolled are notified)</span></label>
            <select id="c" class="select" [(ngModel)]="f.courseId"><option [ngValue]="null">Open class (anyone signed in)</option>
              @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }</select></div>
          <div class="grid-2">
            <div class="field"><label for="w">When</label><input id="w" class="input" type="datetime-local" [(ngModel)]="f.scheduledAt" /></div>
            <div class="field"><label for="d">Length (minutes)</label><input id="d" class="input" type="number" min="5" max="600" [(ngModel)]="f.durationMinutes" /></div>
          </div>
          <div class="field"><label for="p">Ticket price in coins <span class="faint">(0 = free)</span></label><input id="p" class="input" type="number" min="0" [(ngModel)]="f.priceCoins" /></div>
          <div class="field"><label for="ds">Description <span class="faint">(optional)</span></label><textarea id="ds" class="textarea" rows="2" [(ngModel)]="f.description" maxlength="1000"></textarea></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="formOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="save()" [disabled]="!f.title.trim()">Schedule</button></div>
        </div>
      }
    </app-modal>

    <app-modal [title]="'Register: ' + (attendanceFor()?.title ?? '')" [open]="!!attendanceFor()" (closed)="attendanceFor.set(null)" [width]="620">
      @if (attendanceFor()) {
        @if (attendance().length) {
          <table class="table small">
            <thead><tr><th>Learner</th><th>First joined</th><th>Minutes</th><th>Joins</th></tr></thead>
            <tbody>@for (a of attendance(); track a.userId) { <tr><td><strong>{{ a.name }}</strong><div class="faint">{{ a.email }}</div></td>
              <td>{{ a.firstJoined | date: 'd MMM HH:mm' }}</td><td>{{ a.minutes }}</td><td>{{ a.joins }}</td></tr> }</tbody>
          </table>
        } @else { <p class="muted">Nobody has joined yet.</p> }
      }
    </app-modal>
  `,
  styles: [`
    .roompage { max-width: none; }
    .sub { margin: 20px 0 10px; }
    .list { display: flex; flex-direction: column; gap: 10px; }
    .item { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; }
    .when { width: 56px; height: 56px; border-radius: 12px; background: var(--primary-soft); color: var(--primary); display: flex; flex-direction: column; align-items: center;
      justify-content: center; flex-shrink: 0; line-height: 1.05; }
    .when strong { font-size: 1.2rem; } .when span { font-size: .7rem; text-transform: uppercase; }
    .when.now { background: #fee2e2; color: #dc2626; } .when.now strong { font-size: .8rem; letter-spacing: .06em; }
    .pulse { width: 10px; height: 10px; border-radius: 50%; background: #ef4444; animation: pulse 1.2s infinite; margin-bottom: 3px; }
    @keyframes pulse { 50% { opacity: .3; } }
    .body { flex: 1; min-width: 220px; display: flex; flex-direction: column; gap: 2px; }
    .ok { color: var(--success); }
    .acts { display: flex; gap: 6px; }
    .tip { margin-top: 20px; }
  `],
})
export class LivePage {
  private api = inject(LiveApi);
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  protected readonly canHost = inject(AuthService).can('live.host');
  protected readonly sessions = signal<LiveSession[] | null>(null);
  protected readonly courses = signal<Course[]>([]);
  protected readonly inRoom = signal<LiveSession | null>(null);
  protected readonly formOpen = signal(false);
  protected readonly attendanceFor = signal<LiveSession | null>(null);
  protected readonly attendance = signal<LiveAttendee[]>([]);
  protected readonly groups = computed(() => {
    const l = this.sessions() ?? [];
    return [{ label: 'Live now', items: l.filter(s => s.status === 'LIVE') }, { label: 'Coming up', items: l.filter(s => s.status === 'SCHEDULED') },
      { label: 'Recently ended', items: l.filter(s => s.status === 'ENDED') }];
  });
  protected f = { title: '', courseId: null as number | null, scheduledAt: '', durationMinutes: 40, priceCoins: 0, description: '' };

  constructor() {
    if (this.canHost) this.catalog.mine(0, 100).subscribe({ next: p => this.courses.set(p.content), error: () => {} });
    this.route.queryParamMap.subscribe(q => {
      const id = Number(q.get('room')) || null;
      if (id) this.api.get(id).subscribe({ next: s => this.inRoom.set(s), error: () => this.leaveRoom() });
      else { this.inRoom.set(null); this.load(); }
    });
  }

  private load() { this.api.list().subscribe(l => this.sessions.set(l)); }

  protected openForm() {
    this.f = { title: '', courseId: null, scheduledAt: '', durationMinutes: 40, priceCoins: 0, description: '' };
    this.formOpen.set(true);
  }

  protected save() {
    this.api.create({ ...this.f, scheduledAt: this.f.scheduledAt ? this.f.scheduledAt + ':00' : null, description: this.f.description || null }).subscribe(() => {
      this.formOpen.set(false);
      this.toast.success('Class scheduled — learners have been notified');
      this.load();
    });
  }

  protected startAndJoin(s: LiveSession) {
    if (s.status === 'LIVE') { this.join(s); return; }
    this.api.start(s.id).subscribe(() => this.join(s));
  }
  protected join(s: LiveSession) { void this.router.navigate([], { queryParams: { room: s.id } }); }
  protected leaveRoom() { void this.router.navigate([], { queryParams: {} }); }

  protected buy(s: LiveSession) {
    if (!confirm(`Buy a ticket for ${s.priceCoins} coins?`)) return;
    this.api.buy(s.id).subscribe(() => { this.toast.success('Ticket bought'); this.load(); });
  }

  protected remove(s: LiveSession) {
    if (!confirm(`Delete "${s.title}"?`)) return;
    this.api.remove(s.id).subscribe(() => this.load());
  }

  protected showAttendance(s: LiveSession) {
    this.attendance.set([]);
    this.attendanceFor.set(s);
    this.api.attendance(s.id).subscribe(a => this.attendance.set(a));
  }
}
