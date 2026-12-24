import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { Course, QaQuestion } from '../../core/models';
import { CatalogApi } from '../../data/catalog.api';
import { EngagementApi } from '../../data/engagement.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';
import { QaThreadComponent } from '../engagement/qa-thread.component';

/** Instructor Q&A inbox across their courses: unanswered first, filter by course, answer in place. */
@Component({
  selector: 'app-questions-page',
  imports: [FormsModule, AvatarComponent, QaThreadComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="Q&A" [subtitle]="awaiting() + ' question' + (awaiting() === 1 ? '' : 's') + ' waiting for you'">
        <div class="input-group" style="width:220px">
          <app-icon class="icon-left" name="search" [size]="16" />
          <input class="input" placeholder="Search questions" (input)="search$.next($any($event.target).value)" />
        </div>
        <select class="select" style="width:240px" [ngModel]="courseId()" (ngModelChange)="courseId.set($event); load(0)" aria-label="Course">
          <option [ngValue]="null">All my courses</option>
          @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
        </select>
        <label class="chip" [class.active]="unanswered()">
          <input type="checkbox" hidden [checked]="unanswered()" (change)="unanswered.set(!unanswered()); load(0)" />Needs my answer</label>
      </app-page-header>

      <div class="split" [class.has-open]="openId()">
        <div class="card pad-0 list">
          @if (loading() && !items().length) { <div class="skeleton" style="height:220px;margin:16px"></div> }
          @for (x of items(); track x.id) {
            <button class="qrow" type="button" [class.active]="x.id === openId()" (click)="openId.set(x.id)">
              <app-avatar [name]="x.userName" [src]="x.userAvatarUrl" />
              <span class="stack-sm body">
                <strong class="clamp1">{{ x.title }}</strong>
                <span class="faint small clamp1">{{ x.courseTitle }}{{ x.lessonTitle ? ' · ' + x.lessonTitle : '' }}</span>
                <span class="faint small">{{ x.userName }} · {{ x.createdAt | ago }}</span>
              </span>
              <span class="meta">
                @if (!x.instructorAnswered) { <span class="badge warning">New</span> }
                @else if (x.resolved) { <span class="badge success">Resolved</span> }
                <span class="faint small"><app-icon name="message-circle" [size]="13" /> {{ x.answerCount }}</span>
              </span>
            </button>
          } @empty {
            @if (!loading()) { <app-empty icon="messages-square" title="No questions here" text="When learners ask questions in your courses they appear here." /> }
          }
          <app-paginator [page]="page()" [size]="size" [total]="total()" (pageChange)="load($event)" />
        </div>

        <div class="card thread">
          @if (openId(); as qid) {
            <app-qa-thread [questionId]="qid" [showCourse]="true" (back)="openId.set(null)" (changed)="refresh()" />
          } @else {
            <app-empty icon="message-circle" title="Pick a question" text="Select a question to read it and post your answer." />
          }
        </div>
      </div>
    </div>
  `,
  styles: [`
    .split { display: grid; grid-template-columns: minmax(300px, 420px) minmax(0, 1fr); gap: 18px; align-items: start; }
    .list { overflow: hidden; }
    .qrow { display: flex; gap: 12px; width: 100%; padding: 13px 16px; border: 0; border-bottom: 1px solid var(--border); background: none;
      color: inherit; text-align: left; cursor: pointer; align-items: flex-start; }
    .qrow:hover { background: var(--surface-2); }
    .qrow.active { background: var(--primary-soft); box-shadow: inset 3px 0 0 var(--primary); }
    .body { flex: 1; min-width: 0; gap: 2px; }
    .clamp1 { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .meta { display: flex; flex-direction: column; align-items: flex-end; gap: 6px; }
    .thread { position: sticky; top: calc(var(--topbar-h) + 16px); min-height: 300px; }
    @media (max-width: 960px) {
      .split { grid-template-columns: 1fr; }
      .split.has-open .list { display: none; }
      .split:not(.has-open) .thread { display: none; }
      .thread { position: static; }
    }
  `],
})
export class QuestionsPage {
  private api = inject(EngagementApi);
  private catalog = inject(CatalogApi);
  private auth = inject(AuthService);

  /** ?question= opens a question directly (notification links). */
  readonly question = input<string>();

  protected readonly items = signal<QaQuestion[]>([]);
  protected readonly courses = signal<Course[]>([]);
  protected readonly courseId = signal<number | null>(null);
  protected readonly unanswered = signal(false);
  protected readonly openId = signal<number | null>(null);
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly awaiting = signal(0);
  protected readonly loading = signal(false);
  protected readonly size = 15;
  protected readonly search$ = new Subject<string>();
  private q = '';

  constructor() {
    effect(() => { const id = this.question(); if (id) untracked(() => this.openId.set(+id)); });
    if (this.auth.can('courses.view_own')) this.catalog.mine(0, 100).subscribe(p => this.courses.set(p.content));
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.q = q; this.load(0); });
    this.refresh();
  }

  protected refresh() {
    this.load(this.page());
    this.api.inboxCount().subscribe({ next: r => this.awaiting.set(r.awaiting), error: () => {} });
  }

  protected load(page: number) {
    this.loading.set(true);
    this.api.inbox({ courseId: this.courseId(), unanswered: this.unanswered(), q: this.q, page, size: this.size }).subscribe({
      next: p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }
}
