import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth.service';
import { QaAnswer, QaQuestion, QaThread } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { EngagementApi } from '../../data/engagement.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

/** One question with its answers, an answer box, and resolve/delete actions. */
@Component({
  selector: 'app-qa-thread',
  imports: [FormsModule, AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button class="btn btn-ghost btn-sm back" type="button" (click)="back.emit()"><app-icon name="arrow-left" [size]="16" /> All questions</button>
    @if (thread(); as t) {
      <article class="q">
        <div class="row">
          <app-avatar [name]="t.question.userName" [src]="t.question.userAvatarUrl" />
          <div class="stack-sm" style="gap:0;flex:1;min-width:0"><strong>{{ t.question.userName }}</strong>
            <span class="faint small">{{ t.question.createdAt | ago }}@if (t.question.lessonTitle) { · {{ t.question.lessonTitle }} }@if (showCourse()) { · {{ t.question.courseTitle }} }</span></div>
          @if (t.question.resolved) { <span class="badge success"><app-icon name="circle-check" [size]="13" /> Resolved</span> }
        </div>
        <h3>{{ t.question.title }}</h3>
        @if (t.question.body) { <p class="txt">{{ t.question.body }}</p> }
        @if (t.canModerate) {
          <div class="row actions">
            <button class="btn btn-outline btn-sm" type="button" (click)="toggleResolved(t.question)">
              <app-icon [name]="t.question.resolved ? 'circle' : 'check-check'" [size]="15" /> {{ t.question.resolved ? 'Reopen' : 'Mark resolved' }}</button>
            <button class="btn btn-ghost btn-sm danger" type="button" (click)="deleteQuestion(t.question)"><app-icon name="trash-2" [size]="15" /> Delete</button>
          </div>
        }
      </article>

      <h4 class="muted">{{ t.answers.length }} answer{{ t.answers.length === 1 ? '' : 's' }}</h4>
      @for (a of t.answers; track a.id) {
        <div class="a" [class.instructor]="a.byInstructor">
          <app-avatar [name]="a.userName" [src]="a.userAvatarUrl" />
          <div class="stack-sm" style="gap:4px;flex:1;min-width:0">
            <div class="row" style="gap:8px"><strong>{{ a.userName }}</strong>
              @if (a.byInstructor) { <span class="badge primary">Instructor</span> }
              <span class="faint small">{{ a.createdAt | ago }}</span>
              <span class="spacer"></span>
              @if (t.canModerate || a.userId === myId()) {
                <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="deleteAnswer(a)" aria-label="Delete answer"><app-icon name="trash-2" [size]="14" /></button>
              }
            </div>
            <p class="txt">{{ a.body }}</p>
          </div>
        </div>
      }

      <form class="reply stack-sm" (ngSubmit)="answer()" #f="ngForm">
        <textarea class="input" name="body" rows="3" [(ngModel)]="draft" required maxlength="4000" placeholder="Write an answer…"></textarea>
        <div class="row"><span class="spacer"></span>
          <button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()"><app-icon name="send" [size]="16" /> Post answer</button></div>
      </form>
    } @else {
      <div class="skeleton" style="height:160px"></div>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 14px; }
    .back { align-self: flex-start; }
    .q { display: flex; flex-direction: column; gap: 10px; padding-bottom: 14px; border-bottom: 1px solid var(--border); }
    .txt { white-space: pre-wrap; margin: 0; line-height: 1.6; }
    .actions { gap: 8px; }
    .danger { color: var(--danger); }
    .a { display: flex; gap: 12px; padding: 12px; border-radius: var(--radius); background: var(--surface-2); }
    .a.instructor { background: var(--primary-soft); border-left: 3px solid var(--primary); }
    .reply textarea { resize: vertical; }
  `],
})
export class QaThreadComponent {
  private api = inject(EngagementApi);
  private toast = inject(ToastService);
  private auth = inject(AuthService);
  protected readonly myId = computed(() => this.auth.user()?.id ?? null);

  readonly questionId = input.required<number>();
  readonly showCourse = input(false);
  readonly back = output<void>();
  /** Emitted after any change so the list can refresh its counts. */
  readonly changed = output<void>();

  protected readonly thread = signal<QaThread | null>(null);
  protected readonly busy = signal(false);
  protected draft = '';

  constructor() {
    effect(() => this.load(this.questionId()));
  }

  private load(id: number) {
    this.thread.set(null);
    this.api.thread(id).subscribe({ next: t => this.thread.set(t), error: () => this.back.emit() });
  }

  protected answer() {
    this.busy.set(true);
    this.api.answer(this.questionId(), this.draft).subscribe({
      next: a => {
        this.busy.set(false);
        this.draft = '';
        this.thread.update(t => t && ({
          ...t, answers: a.byInstructor ? [a, ...t.answers] : [...t.answers, a],
          question: { ...t.question, answerCount: t.question.answerCount + 1, instructorAnswered: t.question.instructorAnswered || a.byInstructor },
        }));
        this.changed.emit();
      },
      error: () => this.busy.set(false),
    });
  }

  protected toggleResolved(q: QaQuestion) {
    this.api.resolve(q.id, !q.resolved).subscribe(updated => {
      this.thread.update(t => t && ({ ...t, question: updated }));
      this.changed.emit();
    });
  }

  protected deleteQuestion(q: QaQuestion) {
    if (!confirm('Delete this question and all its answers?')) return;
    this.api.deleteQuestion(q.id).subscribe(() => { this.toast.success('Question deleted'); this.changed.emit(); this.back.emit(); });
  }

  protected deleteAnswer(a: QaAnswer) {
    if (!confirm('Delete this answer?')) return;
    this.api.deleteAnswer(a.id).subscribe(() => {
      this.thread.update(t => t && ({ ...t, answers: t.answers.filter(x => x.id !== a.id),
        question: { ...t.question, answerCount: Math.max(0, t.question.answerCount - 1) } }));
      this.changed.emit();
    });
  }
}
