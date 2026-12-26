import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Course } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { BrandingService } from '../../core/branding.service';
import { CatalogApi } from '../../data/catalog.api';
import { CLASS_GROUPS, CLASS_LEVELS, LessonPlan, PlanningApi, Scheme, Step, Week, classLabel } from '../../data/planning.api';
import { UI } from '../../shared/ui';

type View = 'plans' | 'schemes' | 'plan' | 'scheme';
const STATUS: Record<string, { label: string; tone: string }> = {
  DRAFT: { label: 'Draft', tone: '' }, READY: { label: 'Ready to teach', tone: 'info' }, TAUGHT: { label: 'Taught', tone: 'success' }, CHECKED: { label: 'Checked', tone: 'primary' },
};
const blankSteps = (): Step[] => [
  { stage: 'Introduction', minutes: 5, teacher: '', learners: '' }, { stage: 'Step 1', minutes: 10, teacher: '', learners: '' },
  { stage: 'Step 2', minutes: 15, teacher: '', learners: '' }, { stage: 'Conclusion', minutes: 5, teacher: '', learners: '' },
];
const blankWeek = (n: number): Week => ({ weekNo: n, weekEnding: null, topic: '', objectives: null, competences: null, content: null, methods: null, media: null, references: null, evaluation: null });

/** Teaching › Lesson plans: Detailed Lesson Plans (DLP) and Schemes of Work, exported as PDFs; heads of department check them. */
@Component({
  selector: 'app-lesson-plans-page',
  imports: [FormsModule, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      @switch (view()) {
        @case ('plan') {
          @if (plan(); as p) {
            <app-page-header [eyebrow]="reviewMode ? 'Plan checking' : 'Detailed lesson plan'" [title]="p.id ? p.topic || 'Lesson plan' : 'New lesson plan'"
              [subtitle]="p.teacherName ? 'By ' + p.teacherName : ''">
              <button class="btn btn-ghost" type="button" (click)="back()"><app-icon name="chevron-left" [size]="16" /> Back</button>
              @if (p.id) { <button class="btn btn-outline" type="button" (click)="pdfPlan(p)"><app-icon name="file-down" [size]="16" /> PDF</button> }
              @if (!readonly()) { <button class="btn btn-primary" type="button" (click)="savePlan()" [disabled]="busy() || !p.subject.trim() || !p.topic.trim()"><app-icon name="save" [size]="16" /> Save</button> }
            </app-page-header>
            @if (p.checkedAt) { <div class="card checked"><app-icon name="clipboard-check" [size]="18" /><div><strong>Checked by {{ p.checkedBy }} on {{ p.checkedAt | date: 'd MMM yyyy' }}</strong>@if (p.supervisorComment) { <p>{{ p.supervisorComment }}</p> }</div></div> }
            <fieldset class="form" [disabled]="readonly()">
              @if (!readonly() && schemes().length) {
                <div class="card prefill">
                  <app-icon name="layers" [size]="16" /> <span class="small">Start from your scheme of work:</span>
                  <select class="select sm" [ngModel]="p.schemeId" (ngModelChange)="pickScheme($event)"><option [ngValue]="null">— none —</option>
                    @for (s of schemes(); track s.id) { <option [ngValue]="s.id">{{ s.subject }} · {{ s.classLabel }} {{ s.className }} · Term {{ s.term }} {{ s.year }}</option> }</select>
                  @if (schemeWeeks().length) {
                    <select class="select sm" [ngModel]="p.schemeWeek" (ngModelChange)="pickWeek($event)"><option [ngValue]="null">Week…</option>
                      @for (w of schemeWeeks(); track $index) { <option [ngValue]="w.weekNo">Week {{ w.weekNo }}: {{ w.topic }}</option> }</select>
                  }
                </div>
              }
              <section class="card grid">
                <div class="field"><label>School</label><input class="input" [(ngModel)]="p.schoolName" maxlength="150" /></div>
                <div class="field"><label>Subject *</label><input class="input" [(ngModel)]="p.subject" maxlength="120" placeholder="e.g. Mathematics" /></div>
                <div class="field"><label>Class</label>
                  <div class="row" style="gap:6px"><select class="select" [(ngModel)]="p.classLevel"><option [ngValue]="null">—</option>
                    @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select>
                    <input class="input" [(ngModel)]="p.className" maxlength="60" placeholder="Stream, e.g. 3 Blue" /></div></div>
                <div class="field"><label>Date</label><input class="input" type="date" [(ngModel)]="p.lessonDate" /></div>
                <div class="field"><label>Time</label><input class="input" type="time" [(ngModel)]="p.startTime" /></div>
                <div class="field"><label>Duration (minutes)</label><input class="input" type="number" min="1" [(ngModel)]="p.durationMinutes" /></div>
                <div class="field"><label>No. of learners</label><input class="input" type="number" min="0" [(ngModel)]="p.learnersCount" /></div>
                <div class="field"><label>Course <span class="faint">(optional)</span></label><select class="select" [(ngModel)]="p.courseId"><option [ngValue]="null">—</option>
                  @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }</select></div>
                <div class="field wide"><label>Topic *</label><input class="input" [(ngModel)]="p.topic" maxlength="255" /></div>
                <div class="field wide"><label>Sub-topic</label><input class="input" [(ngModel)]="p.subTopic" maxlength="255" /></div>
              </section>
              <section class="card stack">
                <div class="field"><label>Objectives <span class="faint">— "By the end of the lesson, learners should be able to:" (one per line)</span></label>
                  <textarea class="textarea" rows="3" [(ngModel)]="p.objectives" placeholder="Identify…&#10;Calculate…&#10;Explain…"></textarea></div>
                <div class="grid2">
                  <div class="field"><label>Competences / skills <span class="faint">(one per line)</span></label><textarea class="textarea" rows="3" [(ngModel)]="p.competences" placeholder="Critical thinking&#10;Problem solving&#10;Communication"></textarea></div>
                  <div class="field"><label>Values</label><textarea class="textarea" rows="3" [(ngModel)]="p.values" placeholder="Unhu/Ubuntu, teamwork, honesty, respect"></textarea></div>
                  <div class="field"><label>Assumed knowledge</label><textarea class="textarea" rows="3" [(ngModel)]="p.assumedKnowledge" placeholder="What learners already know"></textarea></div>
                  <div class="field"><label>Teaching &amp; learning media <span class="faint">(one per line)</span></label><textarea class="textarea" rows="3" [(ngModel)]="p.media" placeholder="Charts&#10;Textbooks&#10;Real objects"></textarea></div>
                  <div class="field"><label>References <span class="faint">(one per line)</span></label><textarea class="textarea" rows="3" [(ngModel)]="p.references" placeholder="Syllabus page; textbook, pages"></textarea></div>
                  <div class="field"><label>Methods</label><textarea class="textarea" rows="3" [(ngModel)]="p.methods" placeholder="Discussion, demonstration, group work, question and answer"></textarea></div>
                </div>
              </section>
              <section class="card stack">
                <div class="row"><h3 style="margin:0">Lesson development</h3><span class="spacer"></span><span class="small muted">{{ totalMinutes() }} min planned</span></div>
                <div class="steps">
                  <div class="srow head"><span>Stage</span><span>Time</span><span>Teacher's activities</span><span>Learners' activities</span><span></span></div>
                  @for (s of p.steps; track $index; let i = $index) {
                    <div class="srow">
                      <input class="input" [(ngModel)]="s.stage" maxlength="120" />
                      <input class="input" type="number" min="0" [(ngModel)]="s.minutes" />
                      <textarea class="textarea" rows="3" [(ngModel)]="s.teacher"></textarea>
                      <textarea class="textarea" rows="3" [(ngModel)]="s.learners"></textarea>
                      @if (!readonly()) { <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="removeStep(i)" aria-label="Remove step"><app-icon name="x" [size]="14" /></button> } @else { <span></span> }
                    </div>
                  }
                </div>
                @if (!readonly()) { <button class="btn btn-ghost btn-sm add" type="button" (click)="addStep()"><app-icon name="plus" [size]="14" /> Add step</button> }
              </section>
              <section class="card grid2">
                <div class="field"><label>Assessment</label><textarea class="textarea" rows="3" [(ngModel)]="p.assessment" placeholder="How you will check learning"></textarea></div>
                <div class="field"><label>Homework / assignment</label><textarea class="textarea" rows="3" [(ngModel)]="p.homework"></textarea></div>
                <div class="field wide2"><label>Self-evaluation <span class="faint">(after the lesson: strengths, weaknesses, way forward)</span></label><textarea class="textarea" rows="3" [(ngModel)]="p.evaluation"></textarea></div>
                <div class="field"><label>Status</label><select class="select" [(ngModel)]="p.status"><option value="DRAFT">Draft</option><option value="READY">Ready to teach</option><option value="TAUGHT">Taught</option></select></div>
              </section>
            </fieldset>
            @if (reviewMode && p.id) {
              <section class="card stack review">
                <h3 style="margin:0">Supervisor's comment</h3>
                <textarea class="textarea" rows="3" [(ngModel)]="comment" placeholder="Comment for the teacher"></textarea>
                <div><button class="btn btn-primary" type="button" (click)="check(p)"><app-icon name="clipboard-check" [size]="16" /> Mark as checked</button></div>
              </section>
            }
          }
        }
        @case ('scheme') {
          @if (scheme(); as s) {
            <app-page-header eyebrow="Scheme of work" [title]="s.id ? s.subject + ' · Term ' + s.term + ' ' + s.year : 'New scheme of work'">
              <button class="btn btn-ghost" type="button" (click)="back()"><app-icon name="chevron-left" [size]="16" /> Back</button>
              @if (s.id) { <button class="btn btn-outline" type="button" (click)="pdfScheme(s)"><app-icon name="file-down" [size]="16" /> PDF</button> }
              <button class="btn btn-primary" type="button" (click)="saveScheme()" [disabled]="busy() || !s.subject.trim()"><app-icon name="save" [size]="16" /> Save</button>
            </app-page-header>
            <section class="card grid">
              <div class="field"><label>School</label><input class="input" [(ngModel)]="s.schoolName" maxlength="150" /></div>
              <div class="field"><label>Subject *</label><input class="input" [(ngModel)]="s.subject" maxlength="120" /></div>
              <div class="field"><label>Class</label>
                <div class="row" style="gap:6px"><select class="select" [(ngModel)]="s.classLevel"><option [ngValue]="null">—</option>
                  @for (g of groups; track g) { <optgroup [label]="g">@for (c of levelsIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }</select>
                  <input class="input" [(ngModel)]="s.className" maxlength="60" placeholder="Stream" /></div></div>
              <div class="field"><label>Term</label><select class="select" [(ngModel)]="s.term"><option [ngValue]="1">Term 1</option><option [ngValue]="2">Term 2</option><option [ngValue]="3">Term 3</option></select></div>
              <div class="field"><label>Year</label><input class="input" type="number" [(ngModel)]="s.year" /></div>
              <div class="field"><label>First week ends on <span class="faint">(fills the dates)</span></label><input class="input" type="date" [(ngModel)]="firstWeekEnd" (change)="fillDates()" /></div>
              <div class="field wide"><label>Aims</label><textarea class="textarea" rows="2" [(ngModel)]="s.aims"></textarea></div>
            </section>
            <div class="weeks">
              @for (w of s.weeks; track $index; let i = $index) {
                <section class="card week">
                  <div class="row" style="gap:8px">
                    <strong>Week</strong><input class="input wk" type="number" min="1" [(ngModel)]="w.weekNo" />
                    <span class="small muted">ending</span><input class="input dt" type="date" [(ngModel)]="w.weekEnding" />
                    <span class="spacer"></span>
                    @if (s.id && w.topic) { <button class="btn btn-ghost btn-sm" type="button" (click)="planWeek(s, w)"><app-icon name="notebook-pen" [size]="14" /> Plan a lesson</button> }
                    <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="s.weeks.splice(i, 1)" aria-label="Remove week"><app-icon name="trash-2" [size]="14" /></button>
                  </div>
                  <div class="grid3">
                    <div class="field wide3"><label>Topic</label><input class="input" [(ngModel)]="w.topic" maxlength="255" /></div>
                    <div class="field"><label>Content</label><textarea class="textarea" rows="2" [(ngModel)]="w.content"></textarea></div>
                    <div class="field"><label>Objectives</label><textarea class="textarea" rows="2" [(ngModel)]="w.objectives"></textarea></div>
                    <div class="field"><label>Competences / skills</label><textarea class="textarea" rows="2" [(ngModel)]="w.competences"></textarea></div>
                    <div class="field"><label>Methods &amp; activities</label><textarea class="textarea" rows="2" [(ngModel)]="w.methods"></textarea></div>
                    <div class="field"><label>Media</label><textarea class="textarea" rows="2" [(ngModel)]="w.media"></textarea></div>
                    <div class="field"><label>References</label><textarea class="textarea" rows="2" [(ngModel)]="w.references"></textarea></div>
                    <div class="field wide3"><label>Evaluation <span class="faint">(after teaching)</span></label><input class="input" [(ngModel)]="w.evaluation" /></div>
                  </div>
                </section>
              }
              <button class="btn btn-outline" type="button" (click)="s.weeks.push(newWeek(s))"><app-icon name="plus" [size]="15" /> Add week</button>
            </div>
          }
        }
        @default {
          <app-page-header [eyebrow]="reviewMode ? 'Administration' : 'Teaching'" [title]="reviewMode ? 'Plan checking' : 'Lesson plans'"
            [subtitle]="reviewMode ? 'Read and check the lesson plans teachers have written.' : 'Write Detailed Lesson Plans (DLP) and Schemes of Work, and print them as PDFs.'">
            @if (!reviewMode) {
              @if (view() === 'plans') { <button class="btn btn-primary" type="button" (click)="newPlan()"><app-icon name="plus" [size]="16" /> New lesson plan</button> }
              @else { <button class="btn btn-primary" type="button" (click)="newScheme()"><app-icon name="plus" [size]="16" /> New scheme of work</button> }
            }
          </app-page-header>
          <div class="toolbar">
            <div class="tabs">
              <button class="tab" [class.active]="view() === 'plans'" (click)="go('plans')"><app-icon name="notebook-pen" [size]="15" /> Lesson plans</button>
              <button class="tab" [class.active]="view() === 'schemes'" (click)="go('schemes')"><app-icon name="layers" [size]="15" /> Schemes of work</button>
            </div>
            @if (view() === 'plans') {
              @if (reviewMode) { <select class="select sm" [(ngModel)]="statusFilter" (ngModelChange)="loadPlans()"><option value="">All</option><option value="READY">Ready</option><option value="TAUGHT">Taught</option><option value="CHECKED">Checked</option><option value="DRAFT">Draft</option></select> }
              <input class="input search" [(ngModel)]="q" (keydown.enter)="loadPlans()" placeholder="Search topic, subject{{ reviewMode ? ', teacher' : '' }}…" />
            }
          </div>
          @if (view() === 'plans') {
            @if (plans(); as list) {
              @if (!list.length) { <app-empty icon="notebook-pen" title="No lesson plans yet" [text]="reviewMode ? 'Plans appear here as teachers write them.' : 'Write your first Detailed Lesson Plan.'" /> }
              <div class="rows">
                @for (p of list; track p.id) {
                  <div class="card prow" (click)="openPlan(p.id!)" role="button" tabindex="0" (keydown.enter)="openPlan(p.id!)">
                    <div class="date">@if (p.lessonDate) { <strong>{{ p.lessonDate | date: 'd' }}</strong><span>{{ p.lessonDate | date: 'MMM' }}</span> } @else { <app-icon name="notebook-pen" [size]="18" /> }</div>
                    <div class="body"><strong>{{ p.topic }}</strong><span class="small muted">{{ p.subject }} · {{ p.classLabel }} {{ p.className }}{{ reviewMode ? ' · ' + p.teacherName : '' }}{{ p.schemeWeek ? ' · week ' + p.schemeWeek : '' }}</span></div>
                    <span class="badge" [class]="'badge ' + status(p.status).tone">{{ status(p.status).label }}</span>
                    <div class="acts" (click)="$event.stopPropagation()">
                      <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="pdfPlan(p)" title="PDF"><app-icon name="file-down" [size]="15" /></button>
                      @if (!reviewMode) {
                        <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="copy(p)" title="Copy"><app-icon name="copy" [size]="15" /></button>
                        <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="removePlan(p)" title="Delete"><app-icon name="trash-2" [size]="15" /></button>
                      }
                    </div>
                  </div>
                }
              </div>
            } @else { <div class="skeleton" style="height:200px"></div> }
          } @else {
            @if (!schemes().length) { <app-empty icon="layers" title="No schemes of work yet" [text]="reviewMode ? '' : 'Plan the term week by week, then plan each lesson from it.'" /> }
            <div class="rows">
              @for (s of schemes(); track s.id) {
                <div class="card prow" (click)="openScheme(s.id!)" role="button" tabindex="0" (keydown.enter)="openScheme(s.id!)">
                  <div class="date"><strong>T{{ s.term }}</strong><span>{{ s.year }}</span></div>
                  <div class="body"><strong>{{ s.subject }} · {{ s.classLabel }} {{ s.className }}</strong><span class="small muted">{{ s.weeks.length }} weeks · {{ s.plans }} lesson plans{{ reviewMode ? ' · ' + s.teacherName : '' }}</span></div>
                  <div class="acts" (click)="$event.stopPropagation()">
                    <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="pdfScheme(s)" title="PDF"><app-icon name="file-down" [size]="15" /></button>
                    @if (!reviewMode) { <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="removeScheme(s)" title="Delete"><app-icon name="trash-2" [size]="15" /></button> }
                  </div>
                </div>
              }
            </div>
          }
        }
      }
    </div>
  `,
  styles: [`
    .toolbar { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin: 18px 0 12px; }
    .toolbar .tabs { flex: 1; }
    .search { width: 280px; } .sm { width: auto; height: 34px; padding: 0 8px; }
    .rows { display: flex; flex-direction: column; gap: 8px; }
    .prow { display: flex; align-items: center; gap: 14px; cursor: pointer; }
    .prow:hover { border-color: var(--primary); }
    .date { width: 50px; height: 50px; border-radius: 12px; background: var(--primary-soft); color: var(--primary); display: flex; flex-direction: column; align-items: center; justify-content: center; flex-shrink: 0; line-height: 1.05; }
    .date strong { font-size: 1.1rem; } .date span { font-size: .68rem; text-transform: uppercase; }
    .body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
    .acts { display: flex; gap: 2px; }
    .form { border: 0; padding: 0; margin: 18px 0 0; display: flex; flex-direction: column; gap: 14px; min-width: 0; }
    .grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
    .grid .wide { grid-column: span 2; }
    .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; } .grid2 .wide2 { grid-column: 1 / -1; }
    .grid3 { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; } .grid3 .wide3 { grid-column: 1 / -1; }
    .steps { display: flex; flex-direction: column; gap: 6px; }
    .srow { display: grid; grid-template-columns: 140px 76px 1fr 1fr 34px; gap: 6px; align-items: start; }
    .srow.head span { font-size: .74rem; font-weight: 700; color: var(--text-muted); text-transform: uppercase; }
    .add { align-self: flex-start; }
    .prefill { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 10px 14px; background: var(--primary-soft); border-color: transparent; }
    .checked { display: flex; gap: 10px; align-items: flex-start; margin-top: 14px; background: var(--success-soft); border-color: transparent; color: var(--success); }
    .checked p { margin: 4px 0 0; color: var(--text); }
    .review { margin-top: 14px; border-color: var(--primary); }
    .weeks { display: flex; flex-direction: column; gap: 12px; margin-top: 14px; }
    .week { display: flex; flex-direction: column; gap: 10px; }
    .wk { width: 70px; } .dt { width: 160px; }
    @media (max-width: 900px) { .grid { grid-template-columns: 1fr 1fr; } .grid2, .grid3 { grid-template-columns: 1fr; } .srow { grid-template-columns: 1fr 70px; } .srow textarea { grid-column: 1 / -1; } }
  `],
})
export class LessonPlansPage {
  private api = inject(PlanningApi);
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private brand = inject(BrandingService);
  protected readonly reviewMode = !!this.route.snapshot.data['review'];
  protected readonly groups = CLASS_GROUPS;
  protected readonly view = signal<View>('plans');
  protected readonly plans = signal<LessonPlan[] | null>(null);
  protected readonly schemes = signal<Scheme[]>([]);
  protected readonly plan = signal<LessonPlan | null>(null);
  protected readonly scheme = signal<Scheme | null>(null);
  protected readonly courses = signal<Course[]>([]);
  protected readonly busy = signal(false);
  protected readonly readonly = computed(() => this.reviewMode);
  protected readonly schemeWeeks = computed(() => this.schemes().find(s => s.id === this.plan()?.schemeId)?.weeks ?? []);
  protected q = '';
  protected statusFilter = '';
  protected comment = '';
  protected firstWeekEnd = '';
  private tick = signal(0);
  protected readonly totalMinutes = computed(() => { this.tick(); return (this.plan()?.steps ?? []).reduce((s, x) => s + (Number(x.minutes) || 0), 0); });

  constructor() {
    if (!this.reviewMode) this.catalog.mine(0, 100).subscribe({ next: p => this.courses.set(p.content), error: () => {} });
    this.route.queryParamMap.subscribe(q => {
      const plan = q.get('plan'), scheme = q.get('scheme'), tab = q.get('tab') as View | null;
      if (plan) this.loadPlan(plan);
      else if (scheme) this.loadScheme(scheme);
      else { this.view.set(tab === 'schemes' ? 'schemes' : 'plans'); this.loadPlans(); this.loadSchemes(); }
    });
  }

  protected levelsIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected status(s: string) { return STATUS[s] ?? { label: s, tone: '' }; }
  protected go(v: View) { void this.router.navigate([], { queryParams: { tab: v === 'schemes' ? 'schemes' : null } }); }
  protected back() { void this.router.navigate([], { queryParams: { tab: this.view() === 'scheme' ? 'schemes' : null } }); }
  protected openPlan(id: number) { void this.router.navigate([], { queryParams: { plan: id } }); }
  protected openScheme(id: number) { void this.router.navigate([], { queryParams: { scheme: id } }); }

  loadPlans() { (this.reviewMode ? this.api.review(this.statusFilter, this.q) : this.api.plans(this.q)).subscribe(p => this.plans.set(p.content)); }
  private loadSchemes() { this.api.schemes(this.reviewMode).subscribe(s => this.schemes.set(s)); }

  private loadPlan(id: string) {
    this.view.set('plan');
    if (!this.schemes().length && !this.reviewMode) this.loadSchemes();
    if (id === 'new') { if (!this.plan() || this.plan()!.id) this.plan.set(this.emptyPlan()); return; }
    this.api.plan(Number(id)).subscribe(p => { this.plan.set({ ...p, steps: p.steps.length ? p.steps : blankSteps() }); this.comment = p.supervisorComment ?? ''; });
  }

  private loadScheme(id: string) {
    this.view.set('scheme');
    if (id === 'new') { if (!this.scheme() || this.scheme()!.id) this.scheme.set(this.emptyScheme()); return; }
    this.api.scheme(Number(id)).subscribe(s => this.scheme.set({ ...s, weeks: s.weeks.length ? s.weeks : [blankWeek(1)] }));
  }

  private emptyPlan(): LessonPlan {
    return { courseId: null, schemeId: null, schemeWeek: null, schoolName: this.lastSchool(), subject: '', classLevel: null, className: null,
      lessonDate: new Date().toISOString().slice(0, 10), startTime: null, durationMinutes: 35, learnersCount: null, topic: '', subTopic: null, objectives: null,
      competences: null, values: null, assumedKnowledge: null, media: null, references: null, methods: null, steps: blankSteps(), assessment: null, homework: null,
      evaluation: null, status: 'DRAFT' };
  }

  private emptyScheme(): Scheme {
    return { courseId: null, schoolName: this.lastSchool(), subject: '', classLevel: null, className: null, term: Math.min(3, Math.floor(new Date().getMonth() / 4) + 1),
      year: new Date().getFullYear(), aims: null, weeks: Array.from({ length: 12 }, (_, i) => blankWeek(i + 1)) };
  }

  private lastSchool() { return localStorage.getItem('planning.school') || this.brand.name(); }

  protected newPlan() { this.plan.set(this.emptyPlan()); void this.router.navigate([], { queryParams: { plan: 'new' } }); }
  protected newScheme() { this.scheme.set(this.emptyScheme()); void this.router.navigate([], { queryParams: { scheme: 'new' } }); }

  protected addStep() { const p = this.plan()!; p.steps.push({ stage: 'Step ' + (p.steps.length), minutes: 5, teacher: '', learners: '' }); this.tick.update(x => x + 1); }
  protected removeStep(i: number) { this.plan()!.steps.splice(i, 1); this.tick.update(x => x + 1); }

  protected pickScheme(id: number | null) { const p = this.plan()!; this.plan.set({ ...p, schemeId: id, schemeWeek: null }); }
  protected pickWeek(n: number | null) {
    const p = this.plan()!, s = this.schemes().find(x => x.id === p.schemeId), w = s?.weeks.find(x => x.weekNo === n);
    if (!w || !s) { this.plan.set({ ...p, schemeWeek: n }); return; }
    this.plan.set({ ...p, schemeWeek: n, subject: p.subject || s.subject, classLevel: p.classLevel ?? s.classLevel, className: p.className ?? s.className,
      schoolName: p.schoolName || s.schoolName, topic: p.topic || w.topic, objectives: p.objectives || w.objectives, competences: p.competences || w.competences,
      methods: p.methods || w.methods, media: p.media || w.media, references: p.references || w.references });
  }

  protected planWeek(s: Scheme, w: Week) {
    const p = this.emptyPlan();
    this.plan.set({ ...p, schemeId: s.id!, schemeWeek: w.weekNo, subject: s.subject, classLevel: s.classLevel, className: s.className, schoolName: s.schoolName,
      courseId: s.courseId, topic: w.topic, objectives: w.objectives, competences: w.competences, methods: w.methods, media: w.media, references: w.references });
    if (!this.schemes().length) this.loadSchemes();
    void this.router.navigate([], { queryParams: { plan: 'new' } });
  }

  protected savePlan() {
    const p = this.plan()!;
    this.busy.set(true);
    if (p.schoolName) localStorage.setItem('planning.school', p.schoolName);
    (p.id ? this.api.updatePlan(p.id, p) : this.api.createPlan(p)).subscribe({
      next: saved => {
        this.busy.set(false);
        this.toast.success('Lesson plan saved');
        this.plan.set({ ...saved, steps: saved.steps.length ? saved.steps : blankSteps() });
        if (!p.id) void this.router.navigate([], { queryParams: { plan: saved.id }, replaceUrl: true });
      },
      error: () => this.busy.set(false),
    });
  }

  protected saveScheme() {
    const s = this.scheme()!;
    this.busy.set(true);
    if (s.schoolName) localStorage.setItem('planning.school', s.schoolName);
    (s.id ? this.api.updateScheme(s.id, s) : this.api.createScheme(s)).subscribe({
      next: saved => {
        this.busy.set(false);
        this.toast.success('Scheme of work saved');
        this.scheme.set({ ...saved, weeks: saved.weeks.length ? saved.weeks : [blankWeek(1)] });
        this.loadSchemes();
        if (!s.id) void this.router.navigate([], { queryParams: { scheme: saved.id }, replaceUrl: true });
      },
      error: () => this.busy.set(false),
    });
  }

  protected newWeek(s: Scheme) {
    const last = s.weeks[s.weeks.length - 1];
    const w = blankWeek((last?.weekNo ?? s.weeks.length) + 1);
    if (last?.weekEnding) { const d = new Date(last.weekEnding); d.setDate(d.getDate() + 7); w.weekEnding = d.toISOString().slice(0, 10); }
    return w;
  }

  protected fillDates() {
    const s = this.scheme();
    if (!s || !this.firstWeekEnd) return;
    const start = new Date(this.firstWeekEnd);
    s.weeks.forEach((w, i) => { const d = new Date(start); d.setDate(d.getDate() + i * 7); w.weekEnding = d.toISOString().slice(0, 10); });
    this.scheme.set({ ...s });
  }

  protected check(p: LessonPlan) {
    this.api.check(p.id!, this.comment).subscribe(saved => { this.plan.set(saved); this.toast.success('Plan marked as checked — the teacher can see your comment'); });
  }

  protected copy(p: LessonPlan) { this.api.duplicate(p.id!).subscribe(c => { this.toast.success('Copied — change the date and class'); this.openPlan(c.id!); }); }
  protected removePlan(p: LessonPlan) { if (confirm(`Delete the plan "${p.topic}"?`)) this.api.deletePlan(p.id!).subscribe(() => this.loadPlans()); }
  protected removeScheme(s: Scheme) { if (confirm(`Delete the scheme for ${s.subject} term ${s.term}?`)) this.api.deleteScheme(s.id!).subscribe(() => this.loadSchemes()); }
  protected pdfPlan(p: LessonPlan) { this.api.planPdf(p.id!, `lesson-plan-${(p.subject + '-' + p.topic).toLowerCase().replace(/[^a-z0-9]+/g, '-')}.pdf`); }
  protected pdfScheme(s: Scheme) { this.api.schemePdf(s.id!, `scheme-of-work-${(s.subject + '-term-' + s.term + '-' + s.year).toLowerCase().replace(/[^a-z0-9]+/g, '-')}.pdf`); }
  protected label(id: string | null) { return classLabel(id); }
}
