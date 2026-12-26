import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Course, Curriculum } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AssignmentView, AssignmentsApi, CourseGradebook, GradeCell, Roster, SubmissionView } from '../../data/assignments.api';
import { CatalogApi } from '../../data/catalog.api';
import { UI } from '../../shared/ui';

type Tab = 'assignments' | 'inbox' | 'gradebook';
interface Form { title: string; instructions: string; dueAt: string; maxPoints: number; allowLate: boolean; published: boolean; lessonId: number | null; }
const emptyForm = (): Form => ({ title: '', instructions: '', dueAt: '', maxPoints: 100, allowLate: true, published: true, lessonId: null });

/** Teaching › Assignments & grading: set homework, mark hand-ins with feedback, and see every mark in the gradebook. */
@Component({
  selector: 'app-instructor-assignments-page',
  imports: [FormsModule, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="Assignments & grading" subtitle="Set homework, mark what learners hand in, and follow every mark in the gradebook.">
        @if (tab() === 'assignments' && courseId()) { <button class="btn btn-primary" type="button" (click)="openForm(null)"><app-icon name="plus" [size]="16" /> New assignment</button> }
        @if (tab() === 'gradebook' && book()) { <button class="btn btn-outline" type="button" (click)="exportCsv()"><app-icon name="download" [size]="16" /> Export to Excel (CSV)</button> }
      </app-page-header>

      <div class="bar-row">
        <div class="tabs">
          <button class="tab" [class.active]="tab() === 'assignments'" (click)="setTab('assignments')"><app-icon name="clipboard-list" [size]="15" /> Assignments</button>
          <button class="tab" [class.active]="tab() === 'inbox'" (click)="setTab('inbox')"><app-icon name="inbox" [size]="15" /> To mark @if (inbox().length) { <span class="count">{{ inbox().length }}</span> }</button>
          <button class="tab" [class.active]="tab() === 'gradebook'" (click)="setTab('gradebook')"><app-icon name="graduation-cap" [size]="15" /> Gradebook</button>
        </div>
        @if (tab() !== 'inbox') {
          <select class="select course-pick" [ngModel]="courseId()" (ngModelChange)="pickCourse($event)" aria-label="Course">
            <option [ngValue]="null" disabled>Choose a course</option>
            @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
          </select>
        }
      </div>

      @switch (tab()) {
        @case ('assignments') {
          @if (!courseId()) { <app-empty icon="clipboard-list" title="Choose a course" text="Pick one of your courses above to see and set its assignments." /> }
          @else if (assignments(); as list) {
            @if (!list.length) { <app-empty icon="clipboard-list" title="No assignments yet" text="Create the first one: learners are notified when you publish it." /> }
            @else {
              <div class="list">
                @for (a of list; track a.id) {
                  <div class="card row-item">
                    <div class="body" (click)="openRoster(a)" role="button" tabindex="0" (keydown.enter)="openRoster(a)">
                      <div class="row wrap" style="gap:8px">
                        <strong>{{ a.title }}</strong>
                        @if (!a.published) { <span class="badge">Draft</span> }
                        @if (a.overdue) { <span class="badge warning">Past due</span> }
                      </div>
                      <span class="small muted">{{ a.dueAt ? 'Due ' + (a.dueAt | date: 'EEE d MMM, HH:mm') : 'No due date' }} · {{ a.maxPoints }} points{{ a.lessonTitle ? ' · ' + a.lessonTitle : '' }}</span>
                    </div>
                    <div class="counts small">
                      <div><strong>{{ a.submittedCount ?? 0 }}</strong><span>handed in</span></div>
                      <div><strong>{{ (a.submittedCount ?? 0) - (a.gradedCount ?? 0) }}</strong><span>to mark</span></div>
                    </div>
                    <div class="row" style="gap:4px">
                      <button class="btn btn-outline btn-sm" type="button" (click)="openRoster(a)">Mark</button>
                      <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="openForm(a)" aria-label="Edit"><app-icon name="pencil" [size]="15" /></button>
                      <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="remove(a)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button>
                    </div>
                  </div>
                }
              </div>
            }
          } @else { <div class="skeleton" style="height:200px"></div> }
        }
        @case ('inbox') {
          @if (!inbox().length) { <app-empty icon="check-check" title="All marked" text="New hand-ins from your learners appear here." /> }
          @else {
            <div class="list">
              @for (s of inbox(); track s.id) {
                <button type="button" class="card row-item click" (click)="openGrade(s)">
                  <div class="body"><strong>{{ s.userName }}</strong><span class="small muted">{{ s.assignmentTitle }} · {{ s.courseTitle }}</span></div>
                  <span class="small faint">{{ s.submittedAt | date: 'd MMM, HH:mm' }}</span>
                  @if (s.late) { <span class="badge warning">Late</span> }
                  <span class="btn btn-outline btn-sm">Mark</span>
                </button>
              }
            </div>
          }
        }
        @case ('gradebook') {
          @if (!courseId()) { <app-empty icon="graduation-cap" title="Choose a course" text="Pick a course above to see every learner's marks." /> }
          @else if (book(); as g) {
            <div class="gb-meta small muted">{{ g.rows.length }} learners · class average <strong>{{ g.classAverage === null ? '–' : g.classAverage + '%' }}</strong> · missing work past its due date counts as 0</div>
            @if (!g.rows.length) { <app-empty icon="users" title="No learners yet" text="Learners appear here once they enrol." /> }
            @else {
              <div class="gb-wrap card pad-0">
                <table class="gb">
                  <thead><tr>
                    <th class="sticky">Learner</th><th class="num">Progress</th><th class="num">Overall</th>
                    @for (c of g.columns; track c.key) { <th class="num col" [title]="c.title"><span class="kind">{{ c.kind === 'ASSIGNMENT' ? 'Assignment' : c.kind === 'EXAM' ? 'Exam' : 'Quiz' }}</span>{{ c.title }}</th> }
                  </tr></thead>
                  <tbody>
                    @for (r of g.rows; track r.userId) {
                      <tr>
                        <td class="sticky"><strong>{{ r.name }}</strong><div class="faint small">{{ r.email }}</div></td>
                        <td class="num">{{ r.progress }}%</td>
                        <td class="num"><span class="avg" [class]="tone(r.average)">{{ r.average === null ? '–' : r.average + '%' }}</span>
                          @if (r.missing) { <div class="miss">{{ r.missing }} missing</div> }</td>
                        @for (c of g.columns; track c.key) {
                          @let cell = r.cells[c.key];
                          <td class="num cell" [class]="'st-' + cell.status">{{ cellText(cell, c.kind) }}</td>
                        }
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          } @else { <div class="skeleton" style="height:240px"></div> }
        }
      }
    </div>

    <app-modal [title]="editing() ? 'Edit assignment' : 'New assignment'" [open]="formOpen()" (closed)="formOpen.set(false)" [width]="640">
      @if (formOpen()) {
        <div class="stack">
          <div class="field"><label for="t">Title</label><input id="t" class="input" [(ngModel)]="f.title" maxlength="200" placeholder="e.g. Essay: the water cycle" /></div>
          <div class="field"><label for="i">Instructions</label><textarea id="i" class="textarea" rows="6" [(ngModel)]="f.instructions" maxlength="20000" placeholder="What should learners do and hand in?"></textarea></div>
          <div class="grid-2">
            <div class="field"><label for="d">Due <span class="faint">(optional)</span></label><input id="d" class="input" type="datetime-local" [(ngModel)]="f.dueAt" /></div>
            <div class="field"><label for="p">Out of (points)</label><input id="p" class="input" type="number" min="1" max="1000" [(ngModel)]="f.maxPoints" /></div>
          </div>
          @if (curriculum(); as cur) {
            <div class="field"><label for="l">Linked lesson <span class="faint">(optional)</span></label>
              <select id="l" class="select" [(ngModel)]="f.lessonId">
                <option [ngValue]="null">— none —</option>
                @for (s of cur.sections; track s.id) { <optgroup [label]="s.title">@for (l of s.lessons; track l.id) { <option [ngValue]="l.id">{{ l.title }}</option> }</optgroup> }
              </select></div>
          }
          <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="f.allowLate" /> Accept late work (marked as late)</label>
          <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="f.published" /> Published — learners can see it{{ editing()?.published ? '' : ' and are notified' }}</label>
          @if (editing(); as e) {
            <div class="field"><span class="label">Brief / worksheet <span class="faint">(optional file)</span></span>
              @if (e.attachmentName) {
                <div class="row" style="gap:8px"><a [href]="e.attachmentUrl" target="_blank" rel="noopener"><app-icon name="paperclip" [size]="14" /> {{ e.attachmentName }}</a>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="detach(e)">Remove</button></div>
              }
              <input type="file" class="input" (change)="attach(e, $event)" /></div>
          } @else { <p class="faint small">You can attach a worksheet after saving.</p> }
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="formOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="save()" [disabled]="busy() || !f.title.trim() || !(f.maxPoints >= 1)">{{ busy() ? 'Saving…' : 'Save' }}</button></div>
        </div>
      }
    </app-modal>

    <app-modal [title]="roster()?.assignment?.title ?? 'Submissions'" [open]="!!roster()" (closed)="roster.set(null)" [width]="720">
      @if (roster(); as r) {
        <div class="stack">
          <div class="small muted">{{ r.assignment.submittedCount ?? 0 }} of {{ r.learners.length }} handed in · {{ r.assignment.gradedCount ?? 0 }} marked</div>
          <div class="roster">
            @for (l of r.learners; track l.userId) {
              <div class="r-row">
                <div class="body"><strong>{{ l.name }}</strong><span class="faint small">{{ l.email }}</span></div>
                @if (l.submission; as s) {
                  @if (s.status === 'GRADED') { <span class="score">{{ s.points }}/{{ s.maxPoints }}</span> }
                  @else { <span class="badge" [class.warning]="s.late" [class.info]="!s.late">{{ s.late ? 'Late' : 'Handed in' }}</span> }
                  <button class="btn btn-outline btn-sm" type="button" (click)="openGrade(s)">{{ s.status === 'GRADED' ? 'Review' : 'Mark' }}</button>
                } @else {
                  <span class="badge" [class.danger]="r.assignment.overdue">{{ r.assignment.overdue ? 'Missing' : 'Not yet' }}</span>
                }
              </div>
            }
          </div>
        </div>
      }
    </app-modal>

    <app-modal [title]="grading() ? grading()!.userName + ' — ' + grading()!.assignmentTitle : ''" [open]="!!grading()" (closed)="grading.set(null)" [width]="660">
      @if (grading(); as s) {
        <div class="stack">
          <span class="small muted">Handed in {{ s.submittedAt | date: 'd MMM yyyy, HH:mm' }}{{ s.late ? ' — late' : '' }}</span>
          @if (s.body) { <div class="answer">{{ s.body }}</div> } @else { <p class="faint small">No written answer.</p> }
          @if (s.fileUrl) { <a class="btn btn-outline btn-sm file" [href]="s.fileUrl" target="_blank" rel="noopener"><app-icon name="paperclip" [size]="14" /> {{ s.fileName }}</a> }
          <div class="grid-2">
            <div class="field"><label for="pts">Mark (out of {{ s.maxPoints }})</label><input id="pts" class="input" type="number" min="0" [max]="s.maxPoints" [(ngModel)]="points" /></div>
            <div class="field"><span class="label">Percentage</span><div class="pct">{{ points !== null && points >= 0 ? round(points * 100 / s.maxPoints) + '%' : '–' }}</div></div>
          </div>
          <div class="field"><label for="fb">Feedback <span class="faint">(the learner and their parents see this)</span></label>
            <textarea id="fb" class="textarea" rows="4" [(ngModel)]="feedback" maxlength="10000"></textarea></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="grading.set(null)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="saveGrade(s)" [disabled]="busy() || points === null || points < 0 || points > s.maxPoints">{{ busy() ? 'Saving…' : 'Save mark' }}</button></div>
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .bar-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin: 18px 0 14px; }
    .bar-row .tabs { flex: 1; }
    .course-pick { width: auto; min-width: 260px; max-width: 100%; }
    .count { margin-left: 6px; font-size: .72rem; padding: 1px 7px; border-radius: 999px; background: var(--danger); color: #fff; }
    .list { display: flex; flex-direction: column; gap: 10px; }
    .row-item { display: flex; align-items: center; gap: 14px; }
    .row-item.click { cursor: pointer; width: 100%; text-align: left; font: inherit; color: inherit; }
    .row-item.click:hover { border-color: var(--primary); }
    .body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; cursor: pointer; }
    .counts { display: flex; gap: 8px; }
    .counts div { display: flex; flex-direction: column; align-items: center; min-width: 64px; padding: 4px 8px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .counts strong { font-size: 1.05rem; } .counts span { font-size: .7rem; color: var(--text-muted); }
    .roster { display: flex; flex-direction: column; max-height: 60vh; overflow: auto; }
    .r-row { display: flex; align-items: center; gap: 10px; padding: 9px 4px; border-bottom: 1px solid var(--border); }
    .score { font-weight: 800; color: var(--success); }
    .answer { white-space: pre-wrap; padding: 12px 14px; border-radius: var(--radius-sm); background: var(--surface-2); max-height: 280px; overflow: auto; line-height: 1.55; }
    .file { align-self: flex-start; }
    .pct { font-size: 1.5rem; font-weight: 800; padding-top: 2px; }
    .gb-meta { margin-bottom: 10px; }
    .gb-wrap { overflow: auto; max-height: 70vh; }
    .gb { border-collapse: separate; border-spacing: 0; font-size: .86rem; min-width: 100%; }
    .gb th, .gb td { padding: 8px 10px; border-bottom: 1px solid var(--border); white-space: nowrap; background: var(--surface); }
    .gb thead th { position: sticky; top: 0; z-index: 2; font-size: .74rem; color: var(--text-muted); text-align: left; vertical-align: bottom; }
    .gb .sticky { position: sticky; left: 0; z-index: 1; min-width: 200px; border-right: 1px solid var(--border); }
    .gb thead .sticky { z-index: 3; }
    .gb .num { text-align: right; font-variant-numeric: tabular-nums; }
    .gb .col { max-width: 150px; overflow: hidden; text-overflow: ellipsis; white-space: normal; min-width: 96px; }
    .kind { display: block; font-size: .64rem; text-transform: uppercase; letter-spacing: .05em; color: var(--text-faint); }
    .avg { font-weight: 700; } .avg.good { color: var(--success); } .avg.mid { color: var(--warning); } .avg.low { color: var(--danger); }
    .miss { font-size: .7rem; color: var(--danger); }
    .cell.st-MISSING { color: var(--danger); background: var(--danger-soft); }
    .cell.st-FAILED { color: var(--danger); }
    .cell.st-SUBMITTED, .cell.st-LATE { color: var(--accent); font-style: italic; }
    .cell.st-NONE { color: var(--text-faint); }
  `],
})
export class InstructorAssignmentsPage {
  private api = inject(AssignmentsApi);
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);

  protected readonly tab = signal<Tab>('assignments');
  protected readonly courses = signal<Course[]>([]);
  protected readonly courseId = signal<number | null>(null);
  protected readonly curriculum = signal<Curriculum | null>(null);
  protected readonly assignments = signal<AssignmentView[] | null>(null);
  protected readonly inbox = signal<SubmissionView[]>([]);
  protected readonly book = signal<CourseGradebook | null>(null);
  protected readonly roster = signal<Roster | null>(null);
  protected readonly grading = signal<SubmissionView | null>(null);
  protected readonly formOpen = signal(false);
  protected readonly editing = signal<AssignmentView | null>(null);
  protected readonly busy = signal(false);
  protected readonly courseTitle = computed(() => this.courses().find(c => c.id === this.courseId())?.title ?? 'course');
  protected f: Form = emptyForm();
  protected points: number | null = null;
  protected feedback = '';

  constructor() {
    const q = this.route.snapshot.queryParamMap;
    const tab = q.get('tab') as Tab | null;
    if (tab) this.tab.set(tab);
    const course = Number(q.get('course')) || null;
    const open = Number(q.get('open')) || null;
    this.catalog.mine(0, 100).subscribe(p => {
      this.courses.set(p.content);
      const first = course ?? (p.content.length === 1 ? p.content[0].id : null);
      if (first) this.pickCourse(first, open);
    });
    this.loadInbox();
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    if (t === 'gradebook' && this.courseId()) this.loadBook();
    if (t === 'inbox') this.loadInbox();
    this.syncUrl();
  }

  protected pickCourse(id: number, openId: number | null = null) {
    this.courseId.set(id);
    this.assignments.set(null);
    this.book.set(null);
    this.curriculum.set(null);
    this.catalog.curriculum(id).subscribe(c => this.curriculum.set(c));
    this.loadAssignments(openId);
    if (this.tab() === 'gradebook') this.loadBook();
    this.syncUrl();
  }

  private syncUrl() {
    void this.router.navigate([], { queryParams: { course: this.courseId(), tab: this.tab() === 'assignments' ? null : this.tab() }, replaceUrl: true });
  }

  private loadAssignments(openId: number | null = null) {
    const id = this.courseId();
    if (!id) return;
    this.api.forCourse(id).subscribe(l => {
      this.assignments.set(l);
      if (openId) { const a = l.find(x => x.id === openId); if (a) this.openRoster(a); }
    });
  }
  private loadInbox() { this.api.toGrade().subscribe(l => this.inbox.set(l)); }
  private loadBook() { const id = this.courseId(); if (id) this.api.gradebook(id).subscribe(g => this.book.set(g)); }

  protected openForm(a: AssignmentView | null) {
    this.editing.set(a);
    this.f = a ? { title: a.title, instructions: a.instructions ?? '', dueAt: a.dueAt ? a.dueAt.slice(0, 16) : '', maxPoints: a.maxPoints,
      allowLate: a.allowLate, published: a.published, lessonId: a.lessonId } : emptyForm();
    this.formOpen.set(true);
  }

  protected save() {
    const id = this.courseId();
    if (!id) return;
    const body = { title: this.f.title.trim(), instructions: this.f.instructions.trim() || null, dueAt: this.f.dueAt ? this.f.dueAt + ':00' : null,
      maxPoints: Number(this.f.maxPoints), allowLate: this.f.allowLate, published: this.f.published, lessonId: this.f.lessonId };
    this.busy.set(true);
    const e = this.editing();
    (e ? this.api.update(e.id, body) : this.api.create(id, body)).subscribe({
      next: a => {
        this.busy.set(false);
        this.toast.success(e ? 'Assignment saved' : a.published ? 'Assignment published — learners have been notified' : 'Draft saved');
        this.formOpen.set(false);
        this.loadAssignments();
      },
      error: () => this.busy.set(false),
    });
  }

  protected attach(a: AssignmentView, e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.api.attach(a.id, file).subscribe(v => { this.editing.set(v); this.toast.success('Worksheet attached'); this.loadAssignments(); });
  }
  protected detach(a: AssignmentView) { this.api.detach(a.id).subscribe(v => { this.editing.set(v); this.loadAssignments(); }); }

  protected remove(a: AssignmentView) {
    if (!confirm(`Delete "${a.title}" and all ${a.submittedCount ?? 0} hand-ins? This cannot be undone.`)) return;
    this.api.remove(a.id).subscribe(() => { this.toast.success('Assignment deleted'); this.loadAssignments(); this.loadInbox(); });
  }

  protected openRoster(a: AssignmentView) { this.api.roster(a.id).subscribe(r => this.roster.set(r)); }

  protected openGrade(s: SubmissionView) {
    this.points = s.points;
    this.feedback = s.feedback ?? '';
    this.grading.set(s);
  }

  protected saveGrade(s: SubmissionView) {
    if (this.points === null) return;
    this.busy.set(true);
    this.api.grade(s.id, Number(this.points), this.feedback.trim()).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success('Mark saved — the learner has been notified');
        this.grading.set(null);
        this.loadInbox();
        const r = this.roster();
        if (r) this.openRoster(r.assignment);
        this.loadAssignments();
        if (this.tab() === 'gradebook') this.loadBook();
      },
      error: () => this.busy.set(false),
    });
  }

  protected exportCsv() {
    const id = this.courseId();
    if (id) this.api.gradebookCsv(id, `gradebook-${this.courseTitle().replace(/[^a-z0-9]+/gi, '-').toLowerCase()}.csv`);
  }

  protected tone(v: number | null) { return v === null ? '' : v >= 70 ? 'good' : v >= 50 ? 'mid' : 'low'; }
  protected round(v: number) { return Math.round(v); }
  protected cellText(c: GradeCell | undefined, kind: string) {
    if (!c) return '';
    if (c.status === 'MISSING') return 'missing';
    if (c.status === 'SUBMITTED' || c.status === 'LATE') return c.status === 'LATE' ? 'to mark (late)' : 'to mark';
    if (c.status === 'NONE') return '–';
    return kind === 'ASSIGNMENT' && c.points !== null ? `${c.points} (${c.percent}%)` : `${c.percent}%`;
  }
}
