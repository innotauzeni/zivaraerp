import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { CertificateStatus, Course, Curriculum, LearnerAssessment, Lesson } from '../../core/models';
import { ContentApi } from '../../data/content.api';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { LearningApi } from '../../data/learning.api';
import { CurriculumListComponent } from '../../shared/curriculum-list.component';
import { LessonViewerComponent } from '../../shared/lesson-viewer.component';
import { UI } from '../../shared/ui';
import { AnnouncementsPanelComponent } from '../engagement/announcements-panel.component';
import { QaPanelComponent } from '../engagement/qa-panel.component';

/** Course player: lesson viewer + outline, saves position and completion. */
@Component({
  selector: 'app-player-page',
  imports: [RouterLink, CurriculumListComponent, LessonViewerComponent, QaPanelComponent, AnnouncementsPanelComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (course() && curriculum(); as cur) {
      <div class="player">
        <div class="main-col">
          <div class="row">
            <a class="btn btn-ghost btn-sm" [routerLink]="['/courses', course()!.id]"><app-icon name="arrow-left" [size]="16" /> Course page</a>
            <span class="spacer"></span>
            @if (cur.enrolled) { <span class="small muted">{{ cur.completedLessons }}/{{ cur.lessonCount }} complete</span> }
          </div>

          @if (current(); as l) {
            <app-lesson-viewer [lesson]="l" (position)="savePosition(l, $event)" (ended)="complete(l, true)" />
            <div class="lesson-bar">
              <div class="stack-sm" style="gap:2px;flex:1;min-width:0">
                <span class="faint small">{{ course()!.title }}</span>
                <h2 class="truncate">{{ l.title }}</h2>
              </div>
              <button class="btn btn-outline btn-icon" (click)="go(-1)" [disabled]="!prev()" aria-label="Previous lesson"><app-icon name="chevron-left" /></button>
              @if (cur.enrolled && l.type !== 'QUIZ' && l.type !== 'INTERACTIVE') {
                <button class="btn" [class.btn-success]="l.completed" [class.btn-primary]="!l.completed" (click)="complete(l, !l.completed)">
                  <app-icon [name]="l.completed ? 'circle-check' : 'check'" [size]="16" /> {{ l.completed ? 'Completed' : 'Mark complete' }}
                </button>
              }
              <button class="btn btn-outline btn-icon" (click)="go(1)" [disabled]="!next()" aria-label="Next lesson"><app-icon name="chevron-right" /></button>
            </div>
          } @else {
            <div class="card"><app-empty icon="lock" title="Nothing to play yet" text="Enroll in the course to unlock its lessons.">
              <a class="btn btn-primary" [routerLink]="['/courses', course()!.id]">View course</a></app-empty></div>
          }

          @if (cur.enrolled) {
            <div class="card pad-0 extras">
              <div class="tabs" role="tablist">
                <button type="button" role="tab" class="tab" [class.active]="activeTab() === 'qa'" (click)="activeTab.set('qa')">
                  <app-icon name="messages-square" [size]="16" /> Q&amp;A</button>
                <button type="button" role="tab" class="tab" [class.active]="activeTab() === 'announcements'" (click)="activeTab.set('announcements')">
                  <app-icon name="megaphone" [size]="16" /> Announcements</button>
              </div>
              <div class="tab-body">
                @if (activeTab() === 'qa') {
                  <app-qa-panel [courseId]="course()!.id" [lessonId]="current()?.id ?? null" [lessonTitle]="current()?.title ?? null"
                                [initialQuestion]="question() ? +question()! : null" />
                } @else {
                  <app-announcements-panel [courseId]="course()!.id" />
                }
              </div>
            </div>
          }
        </div>

        <aside class="card pad-0 side">
          <div class="side-head">
            <h3>Course content</h3>
            @if (cur.enrolled) { <app-progress [value]="cur.progressPercent ?? 0" /> }
          </div>
          <app-curriculum-list [curriculum]="cur" [activeId]="current()?.id ?? null" (select)="open($event)" />
          @for (e of exams(); track e.id) {
            <a class="side-card" [routerLink]="['/assess', e.id]">
              <span class="sc-icon exam"><app-icon name="graduation-cap" [size]="18" /></span>
              <span class="stack-sm" style="gap:0;flex:1"><strong>{{ e.title }}</strong>
                <span class="faint small">{{ e.passed ? 'Passed · ' + e.bestPercent + '%' : e.questionCount + ' questions · pass ' + e.passMarkPercent + '%' }}</span></span>
              <app-icon [name]="e.passed ? 'circle-check' : 'chevron-right'" [size]="16" />
            </a>
          }
          @if (cert(); as c) {
            @if (c.earned && c.certificate) {
              <a class="side-card earned" [href]="certUrl(c.certificate.code)" target="_blank" rel="noopener">
                <span class="sc-icon gold"><app-icon name="award" [size]="18" /></span>
                <span class="stack-sm" style="gap:0;flex:1"><strong>Certificate earned 🎉</strong><span class="faint small">View or download</span></span>
              </a>
            } @else if (cur.enrolled) {
              <div class="side-card">
                <span class="sc-icon"><app-icon name="award" [size]="18" /></span>
                <span class="stack-sm" style="gap:0;flex:1"><strong>Certificate</strong>
                  <span class="faint small">{{ c.lessonsRemaining ? c.lessonsRemaining + ' lesson(s) to go' : '' }}{{ c.lessonsRemaining && c.examsToPass.length ? ' · ' : '' }}{{ c.examsToPass.length ? 'pass the final exam' : '' }}</span></span>
              </div>
            }
          }
        </aside>
      </div>
    } @else {
      <div class="skeleton" style="height:420px"></div>
    }
  `,
  styles: [`
    .player { display: grid; grid-template-columns: minmax(0, 1fr) 360px; gap: 20px; align-items: start; animation: fade-up .3s var(--ease); }
    .main-col { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
    .extras .tabs { display: flex; gap: 4px; padding: 6px 10px 0; border-bottom: 1px solid var(--border); overflow-x: auto; }
    .tab { display: inline-flex; align-items: center; gap: 7px; padding: 12px 14px; border: 0; background: none; color: var(--text-muted);
      font-weight: 600; cursor: pointer; border-bottom: 2px solid transparent; margin-bottom: -1px; white-space: nowrap; }
    .tab:hover { color: var(--text); }
    .tab.active { color: var(--primary); border-bottom-color: var(--primary); }
    .tab-body { padding: 18px; }
    .lesson-bar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    .side { position: sticky; top: calc(var(--topbar-h) + 16px); max-height: calc(100vh - var(--topbar-h) - 32px); overflow-y: auto; }
    .side-head { padding: 16px; display: flex; flex-direction: column; gap: 10px; border-bottom: 1px solid var(--border); }
    .side-card { display: flex; align-items: center; gap: 12px; padding: 14px 16px; border-top: 1px solid var(--border); color: var(--text); }
    a.side-card:hover { background: var(--surface-2); text-decoration: none; }
    .side-card.earned { background: var(--warning-soft); }
    .sc-icon { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; background: var(--surface-2); color: var(--text-muted); }
    .sc-icon.exam { background: var(--warning-soft); color: var(--warning); }
    .sc-icon.gold { background: #c9a227; color: #fff; }
    @media (max-width: 1100px) { .player { grid-template-columns: 1fr; } .side { position: static; max-height: none; } }
  `],
})
export class PlayerPage {
  private catalog = inject(CatalogApi);
  private learning = inject(LearningApi);
  private toast = inject(ToastService);

  readonly id = input.required<string>();
  /** Query params (?tab=qa|announcements&question=5), e.g. from a notification. */
  readonly tab = input<string>();
  readonly question = input<string>();
  protected readonly activeTab = signal<'qa' | 'announcements'>('qa');
  protected readonly course = signal<Course | null>(null);
  protected readonly curriculum = signal<Curriculum | null>(null);
  private readonly currentId = signal<number | null>(null);
  private content = inject(ContentApi);
  protected readonly exams = signal<LearnerAssessment[]>([]);
  protected readonly cert = signal<CertificateStatus | null>(null);
  protected certUrl(code: string) { return this.content.pdfUrl(code); }

  private loadExtras(courseId: number) {
    this.content.courseExams(courseId).subscribe({ next: e => this.exams.set(e), error: () => {} });
    this.content.certificateStatus(courseId).subscribe({ next: c => this.cert.set(c), error: () => {} });
  }

  private readonly playable = computed(() =>
    (this.curriculum()?.sections ?? []).flatMap(s => s.lessons).filter(l => l.unlocked));
  protected readonly current = computed(() => this.playable().find(l => l.id === this.currentId()) ?? null);
  private readonly index = computed(() => this.playable().findIndex(l => l.id === this.currentId()));
  protected readonly prev = computed(() => this.playable()[this.index() - 1] ?? null);
  protected readonly next = computed(() => this.playable()[this.index() + 1] ?? null);

  constructor() {
    effect(() => { if (this.tab() === 'announcements' || this.tab() === 'qa') this.activeTab.set(this.tab() as 'qa' | 'announcements'); });
    effect(() => {
      const id = Number(this.id());
      forkJoin([this.catalog.course(id), this.catalog.curriculum(id)]).subscribe(([c, cur]) => {
        this.course.set(c);
        this.curriculum.set(cur);
        // resume: first unlocked lesson not completed yet
        const lessons = cur.sections.flatMap(s => s.lessons).filter(l => l.unlocked);
        this.currentId.set((lessons.find(l => !l.completed) ?? lessons[0])?.id ?? null);
        this.loadExtras(id);
      });
    });
  }

  protected open(l: Lesson) { this.currentId.set(l.id); }

  protected go(step: number) {
    const target = step < 0 ? this.prev() : this.next();
    if (target) this.currentId.set(target.id);
  }

  protected savePosition(l: Lesson, seconds: number) {
    if (!this.curriculum()?.enrolled) return;
    this.learning.saveProgress(l.id, { positionSeconds: seconds }, true).subscribe({ error: () => {} });
    this.patchLesson(l.id, { positionSeconds: seconds });
  }

  protected complete(l: Lesson, completed: boolean) {
    if (!this.curriculum()?.enrolled || l.completed === completed) return;
    this.learning.saveProgress(l.id, { completed }).subscribe(res => {
      this.patchLesson(l.id, { completed });
      this.curriculum.update(c => c && ({ ...c, completedLessons: res.courseProgress.completedLessons, progressPercent: res.courseProgress.percent }));
      if (res.courseCompletedAt && completed) { this.toast.success('🎉 Course completed — congratulations!'); this.loadExtras(this.course()!.id); }
      else if (completed && this.next()) this.go(1);
    });
  }

  private patchLesson(id: number, patch: Partial<Lesson>) {
    this.curriculum.update(c => c && ({
      ...c,
      sections: c.sections.map(s => ({ ...s, lessons: s.lessons.map(x => (x.id === id ? { ...x, ...patch } : x)) })),
    }));
  }
}
