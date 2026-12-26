import { ChangeDetectionStrategy, Component, inject, signal , computed } from '@angular/core';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth.service';
import { LoginEvent, Profile, Session } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AssignmentsApi, Person } from '../../data/assignments.api';
import { EDUCATION_LEVELS, FlashcardsApi } from '../../data/flashcards.api';
import { AccountApi } from '../../data/account.api';
import { AvatarComponent, LoginHistoryComponent, SessionListComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';
import { ApiService } from '../../core/api.service';

type Tab = 'profile' | 'security' | 'activity';

/** The signed-in user's profile, password, devices and sign-in history. */
@Component({
  selector: 'app-profile-page',
  imports: [FormsModule, DatePipe, AvatarComponent, LoginHistoryComponent, SessionListComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (profile(); as p) {
      <div class="page">
        <section class="card cover">
          <label class="photo" title="Change photo">
            <app-avatar [name]="p.fullName" [src]="p.avatarUrl" [size]="96" />
            <span class="photo-edit"><app-icon name="camera" [size]="16" /></span>
            <input type="file" accept="image/jpeg,image/png,image/webp" hidden (change)="upload($event)" />
          </label>
          <div class="stack-sm" style="gap:4px;flex:1;min-width:0">
            <h1>{{ p.fullName }}</h1>
            <span class="muted">{{ p.headline || p.email }}</span>
            <div class="row wrap" style="gap:6px">
              @for (r of p.roles; track r) { <span class="badge primary">{{ r }}</span> }
              <span class="faint small">Member since {{ p.createdAt | date: 'mediumDate' }}</span>
            </div>
          </div>
          @if (p.avatarUrl) { <button class="btn btn-ghost btn-sm" (click)="removePhoto()">Remove photo</button> }
        </section>

        <div class="tabs">
          <button class="tab" [class.active]="tab() === 'profile'" (click)="setTab('profile')"><app-icon name="user-round" [size]="16" /> Profile</button>
          <button class="tab" [class.active]="tab() === 'security'" (click)="setTab('security')"><app-icon name="lock" [size]="16" /> Password & devices</button>
          <button class="tab" [class.active]="tab() === 'activity'" (click)="setTab('activity')"><app-icon name="history" [size]="16" /> Sign-in history</button>
        </div>

        @switch (tab()) {
          @case ('profile') {
            <form class="card form-grid" (ngSubmit)="save()" #f="ngForm">
              <div class="field"><label for="n">Full name</label><input id="n" class="input" name="n" [(ngModel)]="form.fullName" required maxlength="100" /></div>
              <div class="field"><label for="e">Email</label><input id="e" class="input" [value]="p.email" disabled />
                <span class="hint">Ask an administrator to change your email.</span></div>
              <div class="field"><label for="h">Headline</label>
                <input id="h" class="input" name="h" [(ngModel)]="form.headline" maxlength="120" placeholder="e.g. Software engineer & Java instructor" /></div>
              <div class="field"><label for="ph">Phone</label><input id="ph" class="input" name="ph" [(ngModel)]="form.phone" maxlength="30" placeholder="0771234567" /></div>
              <div class="field full"><label for="b">About you</label>
                <textarea id="b" class="textarea" name="b" [(ngModel)]="form.bio" maxlength="2000" rows="5"
                          placeholder="Instructors: this appears on your public profile."></textarea></div>
              <div class="full row"><span class="spacer"></span>
                <button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()"><app-icon name="save" [size]="16" /> Save profile</button></div>
            </form>
          }
          @case ('security') {
            <div class="grid grid-2">
              <form class="card stack" (ngSubmit)="changePassword()" #pf="ngForm">
                <h2>Change password</h2>
                <div class="field"><label for="cp">Current password</label>
                  <input id="cp" class="input" type="password" name="cp" [(ngModel)]="pw.current" required autocomplete="current-password" /></div>
                <div class="field"><label for="np">New password</label>
                  <input id="np" class="input" type="password" name="np" [(ngModel)]="pw.next" required minlength="8" autocomplete="new-password" />
                  <div class="strength"><span [style.width.%]="strength().pct" [style.background]="strength().color"></span></div>
                  <span class="hint">{{ strength().label }}</span></div>
                <div class="field"><label for="rp">Repeat new password</label>
                  <input id="rp" class="input" type="password" name="rp" [(ngModel)]="pw.repeat" required autocomplete="new-password" />
                  @if (pw.repeat && pw.repeat !== pw.next) { <span class="hint" style="color:var(--danger)">Passwords don't match</span> }</div>
                <p class="hint">You'll be signed out of all other devices.</p>
                <button class="btn btn-primary" type="submit" [disabled]="pf.invalid || pw.repeat !== pw.next || busy()">Update password</button>
              </form>

              <section class="card stack">
                <h2>Email notifications</h2>
                <label class="pref">
                  <input type="checkbox" [checked]="emailNotifications()" (change)="toggleEmails($any($event.target).checked)" />
                  <span><strong>Email me about my courses</strong><br />
                    <span class="faint small">Announcements, answers to my questions, receipts, certificates and invitations. Password emails are always sent.</span></span>
                </label>
              </section>

              @if (isLearner()) {
                <section class="card stack">
                  <h2>My stage</h2>
                  <p class="faint small" style="margin:0">Where you are in your learning. Young learners (ECD and Grades 1–3) start in the colourful Kids zone.</p>
                  <select class="select" [ngModel]="stage()" (ngModelChange)="setStage($event)" aria-label="My stage">
                    <option [ngValue]="null">Not set</option>
                    @for (g of classGroups; track g) { <optgroup [label]="g">@for (c of classesIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }
                  </select>
                </section>
                <section class="card stack">
                  <h2>Parents & guardians</h2>
                  <p class="faint small" style="margin:0">Let a parent follow your courses, progress and marks (they cannot change anything). Create a code and give it to them — they enter it under <em>My children</em> after signing up with a parent account.</p>
                  @if (linkCode(); as c) {
                    <div class="pcode"><strong>{{ c.code.slice(0, 4) }}-{{ c.code.slice(4) }}</strong><span class="faint small">valid until {{ c.expiresAt.slice(0, 10) }} · one use</span></div>
                  }
                  <div><button class="btn btn-outline btn-sm" type="button" (click)="newParentCode()"><app-icon name="user-plus" [size]="15" /> {{ linkCode() ? 'New code' : 'Create a link code' }}</button></div>
                  @for (pa of parents(); track pa.id) {
                    <div class="row" style="gap:8px"><app-icon name="users" [size]="15" /><span style="flex:1">{{ pa.name }} <span class="faint small">· {{ pa.email }}</span></span>
                      <button class="btn btn-ghost btn-sm" type="button" (click)="removeParent(pa.id, pa.name)">Remove</button></div>
                  }
                </section>
              }

              <section class="card stack">
                <div class="card-head" style="margin:0"><h2>Signed-in devices</h2>
                  <button class="btn btn-danger btn-sm" (click)="signOutAll()" [disabled]="!sessions().length">Sign out everywhere</button></div>
                <app-session-list [sessions]="sessions()" [canRevoke]="true" (revoke)="revoke($event)" />
              </section>
            </div>
          }
          @case ('activity') {
            <section class="card pad-0">
              <app-login-history [events]="logins()" />
              @if (hasMore()) { <div class="row" style="justify-content:center;padding:12px"><button class="btn btn-outline btn-sm" (click)="more()">Show more</button></div> }
            </section>
          }
        }
      </div>
    } @else {
      <div class="skeleton" style="height:180px"></div>
    }
  `,
  styles: [`
    .pcode { display: flex; flex-direction: column; gap: 2px; padding: 10px 14px; border-radius: var(--radius-sm); background: var(--primary-soft); align-self: flex-start; }
    .pcode strong { font-size: 1.4rem; letter-spacing: .14em; color: var(--primary); }
    .pref { display: flex; gap: 12px; align-items: flex-start; cursor: pointer; }
    .pref input { margin-top: 4px; width: 18px; height: 18px; accent-color: var(--primary); }
    .cover { display: flex; align-items: center; gap: 20px; flex-wrap: wrap; background:
      linear-gradient(var(--surface), var(--surface)) padding-box, var(--hero) border-box; border: 1px solid transparent; }
    .photo { position: relative; cursor: pointer; }
    .photo-edit { position: absolute; right: 0; bottom: 0; width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center;
      background: var(--primary); color: var(--primary-text); border: 3px solid var(--surface); }
    .strength { height: 6px; border-radius: 99px; background: var(--surface-3); overflow: hidden; margin-top: 6px; }
    .strength span { display: block; height: 100%; transition: width .3s, background .3s; }
  `],
})
export class ProfilePage {
  private api = inject(AccountApi);
  private auth = inject(AuthService);
  private toast = inject(ToastService);
  private http = inject(ApiService);
  private assignmentsApi = inject(AssignmentsApi);
  protected readonly parents = signal<Person[]>([]);
  protected readonly linkCode = signal<{ code: string; expiresAt: string } | null>(null);
  protected readonly isLearner = computed(() => this.auth.can('learning.view'));
  protected readonly stages = EDUCATION_LEVELS;
  protected readonly classGroups = CLASS_GROUPS;
  protected classesIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected readonly stage = signal<string | null>(null);
  private flash = inject(FlashcardsApi);

  protected readonly profile = signal<Profile | null>(null);
  protected readonly tab = signal<Tab>('profile');
  protected readonly sessions = signal<Session[]>([]);
  protected readonly logins = signal<LoginEvent[]>([]);
  protected readonly hasMore = signal(false);
  protected readonly busy = signal(false);
  private page = 0;
  protected form = { fullName: '', headline: '' as string | null, bio: '' as string | null, phone: '' as string | null };
  protected pw = { current: '', next: '', repeat: '' };

  protected readonly emailNotifications = signal(true);

  constructor() {
    this.api.profile().subscribe(p => this.show(p));
    if (this.auth.can('learning.view')) this.assignmentsApi.myParents().subscribe(l => this.parents.set(l));
    if (this.auth.can('learning.view')) this.flash.learningProfile().subscribe(p => this.stage.set(p.educationLevel));
    this.http.get<{ emailNotifications: boolean }>('/account/preferences', undefined, true).subscribe({ next: r => this.emailNotifications.set(r.emailNotifications), error: () => {} });
  }

  protected setStage(level: string | null) {
    this.flash.setLearningProfile(level).subscribe(p => { this.stage.set(p.educationLevel); this.toast.success(p.kidsMode ? 'Saved — the Kids zone opens first from now on' : 'Saved'); });
  }

  protected newParentCode() { this.assignmentsApi.parentCode().subscribe(c => this.linkCode.set(c)); }
  protected removeParent(id: number, name: string) {
    if (!confirm(`Stop ${name} from following your progress?`)) return;
    this.assignmentsApi.removeParent(id).subscribe(() => { this.parents.set(this.parents().filter(p => p.id !== id)); this.toast.success('Removed'); });
  }

  protected toggleEmails(on: boolean) {
    this.http.put<{ emailNotifications: boolean }>('/account/preferences', { emailNotifications: on }).subscribe(r => {
      this.emailNotifications.set(r.emailNotifications);
      this.toast.success(on ? 'You will get email updates' : 'Email updates switched off');
    });
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    if (t === 'security') this.api.sessions().subscribe(s => this.sessions.set(s));
    if (t === 'activity' && !this.logins().length) this.loadLogins(0);
  }

  protected save() {
    this.busy.set(true);
    this.api.saveProfile(this.form).subscribe({
      next: p => { this.show(p); this.busy.set(false); this.toast.success('Profile saved'); this.auth.loadMe().subscribe(); },
      error: () => this.busy.set(false),
    });
  }

  protected upload(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.api.uploadAvatar(file).subscribe(p => { this.show(p); this.toast.success('Photo updated'); this.auth.loadMe().subscribe(); });
  }

  protected removePhoto() {
    this.api.removeAvatar().subscribe(p => { this.show(p); this.auth.loadMe().subscribe(); });
  }

  /** The API signs out every device; sign in again here so this tab keeps working. */
  protected changePassword() {
    const email = this.profile()!.email;
    this.busy.set(true);
    this.api.changePassword(this.pw.current, this.pw.next).subscribe({
      next: () => {
        this.auth.login(email, this.pw.next).subscribe(() => {
          this.pw = { current: '', next: '', repeat: '' };
          this.busy.set(false);
          this.toast.success('Password updated — other devices were signed out');
          this.api.sessions().subscribe(s => this.sessions.set(s));
        });
      },
      error: () => this.busy.set(false),
    });
  }

  protected revoke(s: Session) {
    this.api.revokeSession(s.id).subscribe(() => this.sessions.update(list => list.filter(x => x.id !== s.id)));
  }

  protected signOutAll() {
    if (!confirm('Sign out of every device, including this one?')) return;
    this.api.revokeAllSessions().subscribe(() => this.auth.logout());
  }

  protected more() { this.loadLogins(this.page + 1); }

  protected strength() {
    const p = this.pw.next;
    let score = 0;
    if (p.length >= 8) score++;
    if (p.length >= 12) score++;
    if (/[A-Z]/.test(p) && /[a-z]/.test(p)) score++;
    if (/\d/.test(p)) score++;
    if (/[^A-Za-z0-9]/.test(p)) score++;
    const levels = [
      { label: 'At least 8 characters', color: 'var(--danger)' }, { label: 'Weak', color: 'var(--danger)' },
      { label: 'Fair', color: 'var(--warning)' }, { label: 'Good', color: 'var(--warning)' },
      { label: 'Strong', color: 'var(--success)' }, { label: 'Very strong', color: 'var(--success)' },
    ];
    return { ...levels[score], pct: p ? Math.max(10, score * 20) : 0 };
  }

  private loadLogins(page: number) {
    this.api.logins(page, 20).subscribe(res => {
      this.page = page;
      this.logins.update(l => (page === 0 ? res.content : [...l, ...res.content]));
      this.hasMore.set(page + 1 < res.totalPages);
    });
  }

  private show(p: Profile) {
    this.profile.set(p);
    this.form = { fullName: p.fullName, headline: p.headline ?? '', bio: p.bio ?? '', phone: p.phone ?? '' };
  }
}
