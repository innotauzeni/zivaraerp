import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AttemptResult, AttemptView, LearnerAssessment, QuestionView } from '../../core/models';
import { ContentApi } from '../../data/content.api';
import { UI } from '../../shared/ui';

type Stage = 'intro' | 'taking' | 'result';

/** Take a quiz or exam: intro -> timed questions -> marked result with review. */
@Component({
  selector: 'app-assessment-page',
  imports: [RouterLink, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './assessment-page.html',
  styleUrl: './assessment-page.scss',
})
export class AssessmentPage {
  private api = inject(ContentApi);

  readonly id = input.required<string>();
  protected readonly info = signal<LearnerAssessment | null>(null);
  protected readonly stage = signal<Stage>('intro');
  protected readonly attempt = signal<AttemptView | null>(null);
  protected readonly result = signal<AttemptResult | null>(null);
  protected readonly history = signal<AttemptResult[]>([]);
  protected readonly answers = signal<Record<number, number[]>>({});
  protected readonly current = signal(0);
  protected readonly remaining = signal<number | null>(null);
  protected readonly busy = signal(false);
  private timer?: ReturnType<typeof setInterval>;
  private clockSkew = 0;

  protected readonly question = computed(() => this.attempt()?.questions[this.current()] ?? null);
  protected readonly answeredCount = computed(() => Object.values(this.answers()).filter(a => a.length).length);
  protected readonly total = computed(() => this.attempt()?.questions.length ?? 0);
  protected readonly clock = computed(() => {
    const s = this.remaining();
    if (s === null) return null;
    const m = Math.floor(s / 60), sec = s % 60;
    return `${m}:${sec.toString().padStart(2, '0')}`;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearInterval(this.timer));
    effect(() => { this.id(); this.loadInfo(); });
  }

  protected start() {
    this.busy.set(true);
    this.api.start(this.assessmentId()).subscribe({
      next: a => {
        this.busy.set(false);
        this.attempt.set(a);
        this.answers.set({});
        this.current.set(0);
        this.stage.set('taking');
        this.startTimer(a);
      },
      error: () => this.busy.set(false),
    });
  }

  protected isChosen(q: QuestionView, optionId: number) {
    return (this.answers()[q.id] ?? []).includes(optionId);
  }

  protected choose(q: QuestionView, optionId: number) {
    this.answers.update(a => {
      const cur = a[q.id] ?? [];
      const next = q.type === 'MULTIPLE'
        ? (cur.includes(optionId) ? cur.filter(x => x !== optionId) : [...cur, optionId])
        : [optionId];
      return { ...a, [q.id]: next };
    });
  }

  protected go(i: number) {
    if (i >= 0 && i < this.total()) this.current.set(i);
  }

  protected submit(auto = false) {
    const a = this.attempt();
    if (!a || this.busy()) return;
    const unanswered = this.total() - this.answeredCount();
    if (!auto && unanswered > 0 && !confirm(`${unanswered} question(s) unanswered. Submit anyway?`)) return;
    clearInterval(this.timer);
    this.busy.set(true);
    const payload = a.questions.map(q => ({ questionId: q.id, optionIds: this.answers()[q.id] ?? [] }));
    this.api.submit(a.attemptId, payload).subscribe({
      next: r => {
        this.busy.set(false);
        this.result.set(r);
        this.stage.set('result');
        this.loadInfo(false);
        window.scrollTo({ top: 0, behavior: 'smooth' });
      },
      error: () => this.busy.set(false),
    });
  }

  protected optionClass(item: { selectedOptionIds: number[]; correctOptionIds: number[] }, optionId: number) {
    const picked = item.selectedOptionIds.includes(optionId);
    const right = item.correctOptionIds.includes(optionId);
    return right ? 'opt right' : picked ? 'opt wrong' : 'opt';
  }

  protected retry() {
    this.result.set(null);
    this.stage.set('intro');
  }

  protected certificateUrl(code: string) { return this.api.pdfUrl(code); }

  private assessmentId() { return Number(this.id()); }

  private loadInfo(resetStage = true) {
    this.api.assessment(this.assessmentId()).subscribe(i => {
      this.info.set(i);
      if (resetStage && this.stage() !== 'result') this.stage.set('intro');
    });
    this.api.myAttempts(this.assessmentId()).subscribe(h => this.history.set(h));
  }

  private startTimer(a: AttemptView) {
    clearInterval(this.timer);
    if (!a.deadlineAt) { this.remaining.set(null); return; }
    this.clockSkew = new Date(a.serverNow).getTime() - Date.now();
    const tick = () => {
      const left = Math.max(0, Math.round((new Date(a.deadlineAt!).getTime() - (Date.now() + this.clockSkew)) / 1000));
      this.remaining.set(left);
      if (left === 0) this.submit(true); // time is up: hand in what we have
    };
    tick();
    this.timer = setInterval(tick, 1000);
  }
}
