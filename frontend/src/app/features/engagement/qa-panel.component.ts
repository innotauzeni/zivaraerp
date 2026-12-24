import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subject, debounceTime } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { QaQuestion } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { EngagementApi } from '../../data/engagement.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';
import { QaThreadComponent } from './qa-thread.component';

type Filter = 'all' | 'unanswered' | 'mine';

/** Course Q&A inside the player: browse/search questions (all or this lesson), ask, open a thread. */
@Component({
  selector: 'app-qa-panel',
  imports: [FormsModule, AvatarComponent, QaThreadComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (openId(); as qid) {
      <app-qa-thread [questionId]="qid" (back)="close()" (changed)="load(page())" />
    } @else {
      <div class="toolbar">
        <div class="input-group grow">
          <app-icon class="icon-left" name="search" [size]="16" />
          <input class="input" placeholder="Search questions" [ngModel]="q" (ngModelChange)="search$.next($event)" />
        </div>
        <select class="select" [ngModel]="scope()" (ngModelChange)="scope.set($event); load(0)" aria-label="Lessons">
          <option value="course">All lectures</option>
          <option value="lesson" [disabled]="!lessonId()">This lecture</option>
        </select>
        <select class="select" [ngModel]="filter()" (ngModelChange)="filter.set($event); load(0)" aria-label="Filter">
          <option value="all">All questions</option>
          <option value="unanswered">Unanswered</option>
          <option value="mine">My questions</option>
        </select>
        <button class="btn btn-primary" type="button" (click)="askOpen.set(true)"><app-icon name="circle-help" [size]="16" /> Ask a question</button>
      </div>

      @if (loading() && !items().length) { <div class="skeleton" style="height:140px"></div> }
      <div class="list">
        @for (x of items(); track x.id) {
          <button class="qrow" type="button" (click)="openId.set(x.id)">
            <app-avatar [name]="x.userName" [src]="x.userAvatarUrl" />
            <span class="stack-sm body">
              <strong class="title">{{ x.title }}</strong>
              @if (x.body) { <span class="muted small clamp">{{ x.body }}</span> }
              <span class="faint small">{{ x.userName }} · {{ x.lessonTitle ?? 'General' }} · {{ x.createdAt | ago }}</span>
            </span>
            <span class="meta">
              @if (x.resolved) { <span class="badge success">Resolved</span> }
              @else if (x.instructorAnswered) { <span class="badge primary">Instructor answered</span> }
              <span class="answers"><app-icon name="message-circle" [size]="15" /> {{ x.answerCount }}</span>
            </span>
          </button>
        } @empty {
          @if (!loading()) { <app-empty icon="messages-square" title="No questions yet" text="Stuck on something? Ask — your instructor and classmates can answer." /> }
        }
      </div>
      <app-paginator class="flat" [page]="page()" [size]="size" [total]="total()" (pageChange)="load($event)" />
    }

    <app-modal title="Ask a question" [open]="askOpen()" (closed)="askOpen.set(false)" [width]="560">
      @if (askOpen()) {
        <form class="stack" (ngSubmit)="ask()" #f="ngForm">
          @if (lessonTitle()) {
            <label class="check"><input type="checkbox" name="lsn" [(ngModel)]="form.aboutLesson" /> About this lecture: <strong>{{ lessonTitle() }}</strong></label>
          }
          <div class="field"><label for="qt">Question</label>
            <input id="qt" class="input" name="t" [(ngModel)]="form.title" required maxlength="200" placeholder="e.g. Why do we change the sign when dividing by a negative?" /></div>
          <div class="field"><label for="qb">Details <span class="faint">(optional)</span></label>
            <textarea id="qb" class="input" name="b" rows="5" [(ngModel)]="form.body" maxlength="4000" placeholder="Explain what you tried and where you got stuck."></textarea></div>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="askOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()">Post question</button></div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 14px; }
    .toolbar { display: flex; gap: 10px; flex-wrap: wrap; }
    .toolbar .grow { flex: 1 1 220px; }
    .toolbar .select { width: auto; }
    .list { display: flex; flex-direction: column; border: 1px solid var(--border); border-radius: var(--radius); overflow: hidden; }
    .list:empty { display: none; }
    .qrow { display: flex; gap: 12px; align-items: flex-start; padding: 14px 16px; border: 0; border-bottom: 1px solid var(--border);
      background: var(--surface); color: inherit; text-align: left; cursor: pointer; }
    .qrow:last-child { border-bottom: 0; }
    .qrow:hover { background: var(--surface-2); }
    .body { gap: 3px; flex: 1; min-width: 0; }
    .clamp { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
    .meta { display: flex; flex-direction: column; align-items: flex-end; gap: 6px; flex: none; }
    .answers { display: inline-flex; align-items: center; gap: 4px; color: var(--text-muted); font-weight: 600; }
    .check { display: flex; gap: 8px; align-items: center; }
    textarea { resize: vertical; }
  `],
})
export class QaPanelComponent {
  private api = inject(EngagementApi);
  private toast = inject(ToastService);

  readonly courseId = input.required<number>();
  readonly lessonId = input<number | null>(null);
  readonly lessonTitle = input<string | null>(null);
  /** Question to open first (from a notification link). */
  readonly initialQuestion = input<number | null>(null);

  protected readonly items = signal<QaQuestion[]>([]);
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly askOpen = signal(false);
  protected readonly openId = signal<number | null>(null);
  protected readonly scope = signal<'course' | 'lesson'>('course');
  protected readonly filter = signal<Filter>('all');
  protected readonly size = 10;
  protected q = '';
  protected readonly search$ = new Subject<string>();
  protected form = { title: '', body: '', aboutLesson: true };

  constructor() {
    effect(() => { this.courseId(); untracked(() => this.load(0)); });
    effect(() => { const id = this.initialQuestion(); if (id) untracked(() => this.openId.set(id)); });
    // "This lecture" follows the lesson being watched
    effect(() => { this.lessonId(); untracked(() => { if (this.scope() === 'lesson') this.load(0); }); });
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.q = q; this.load(0); });
  }

  load(page: number) {
    this.loading.set(true);
    const lessonId = this.scope() === 'lesson' ? this.lessonId() : null;
    this.api.questions(this.courseId(), { lessonId, q: this.q, filter: this.filter(), page, size: this.size }).subscribe({
      next: p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  protected close() {
    this.openId.set(null);
  }

  protected ask() {
    this.busy.set(true);
    const lessonId = this.form.aboutLesson ? this.lessonId() : null;
    this.api.ask(this.courseId(), { lessonId, title: this.form.title, body: this.form.body }).subscribe({
      next: q => {
        this.busy.set(false);
        this.askOpen.set(false);
        this.form = { title: '', body: '', aboutLesson: true };
        this.toast.success('Question posted');
        this.load(0);
        this.openId.set(q.id);
      },
      error: () => this.busy.set(false),
    });
  }
}
