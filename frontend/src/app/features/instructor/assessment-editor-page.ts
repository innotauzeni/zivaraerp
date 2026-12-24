import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AssessmentDetail, AssessmentRequest, ImportResult, QuestionRequest, QuestionType, QuestionView, ResultRow } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { ContentApi } from '../../data/content.api';
import { UI, clientPage } from '../../shared/ui';

type Tab = 'questions' | 'settings' | 'results';

/** Edit a quiz/exam: questions (manual or spreadsheet import), settings, results & Excel export. */
@Component({
  selector: 'app-assessment-editor-page',
  imports: [FormsModule, RouterLink, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './assessment-editor-page.html',
  styles: [`
    .results-tools { padding: 14px 20px; gap: 10px; flex-wrap: wrap; }
    .q { display: flex; gap: 14px; }
    .qn { width: 32px; height: 32px; border-radius: 9px; display: grid; place-items: center; flex: none; font-weight: 700;
      background: var(--primary-soft); color: var(--primary); }
    .opt { display: flex; align-items: center; gap: 8px; padding: 6px 10px; border-radius: 8px; font-size: .9rem; color: var(--text-muted); }
    .opt.right { background: var(--success-soft); color: var(--success); font-weight: 600; }
    .opt-row { display: flex; align-items: center; gap: 8px; }
    .opt-row .input { flex: 1; }
    .drop { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 22px; border: 2px dashed var(--border); border-radius: var(--radius);
      text-align: center; cursor: pointer; }
    .drop:hover { border-color: var(--primary); }
    .errors { max-height: 220px; overflow: auto; padding: 10px 14px; border-radius: 10px; background: var(--danger-soft); color: var(--danger); font-size: .85rem; }
  `],
})
export class AssessmentEditorPage {
  private api = inject(ContentApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  readonly id = input.required<string>();
  protected readonly assessmentId = computed(() => Number(this.id()));
  protected readonly d = signal<AssessmentDetail | null>(null);
  protected readonly tab = signal<Tab>('questions');
  protected readonly results = signal<ResultRow[]>([]);
  protected readonly resultQ = signal('');
  protected readonly resultFilter = signal<'' | 'pass' | 'fail'>('');
  protected readonly resultPage = signal(0);
  protected readonly resultSize = signal(25);
  private readonly filteredResults = computed(() => {
    const q = this.resultQ().toLowerCase().trim(), f = this.resultFilter();
    return this.results().filter(r => (!f || r.passed === (f === 'pass'))
      && (!q || r.fullName.toLowerCase().includes(q) || r.email.toLowerCase().includes(q)));
  });
  protected readonly resultView = computed(() => clientPage(this.filteredResults(), this.resultPage(), this.resultSize()));
  protected readonly passCount = computed(() => this.results().filter(r => r.passed).length);
  protected readonly importResult = signal<ImportResult | null>(null);
  protected readonly qModal = signal<QuestionView | 'new' | null>(null);
  protected settings: AssessmentRequest = this.blankSettings();
  protected qForm: QuestionRequest = this.blankQuestion();

  constructor() {
    effect(() => { this.assessmentId(); this.load(); });
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    if (t === 'results') this.api.results(this.assessmentId()).subscribe(r => this.results.set(r));
  }

  // ---------- settings ----------
  protected saveSettings() {
    const body = { ...this.settings, timeLimitMinutes: this.settings.timeLimitMinutes || null, maxAttempts: this.settings.maxAttempts || null };
    this.api.updateAssessment(this.assessmentId(), body).subscribe(() => { this.toast.success('Settings saved'); this.load(); });
  }

  protected togglePublish() {
    this.settings.published = !this.settings.published;
    this.saveSettings();
  }

  protected remove() {
    if (!confirm('Delete this quiz/exam with all questions and results?')) return;
    const courseId = this.d()!.assessment.courseId;
    this.api.deleteAssessment(this.assessmentId()).subscribe(() => {
      this.toast.success('Deleted');
      this.router.navigate(['/instructor/courses', courseId]);
    });
  }

  // ---------- questions ----------
  protected openQuestion(q: QuestionView | null) {
    this.qForm = q
      ? { text: q.text, type: q.type, points: q.points, explanation: q.explanation, options: q.options.map(o => ({ text: o.text, correct: !!o.correct })) }
      : this.blankQuestion();
    this.qModal.set(q ?? 'new');
  }

  protected setType(t: QuestionType) {
    this.qForm.type = t;
    if (t === 'TRUE_FALSE') this.qForm.options = [{ text: 'True', correct: true }, { text: 'False', correct: false }];
    else if (this.qForm.options.length < 2) this.qForm.options = this.blankQuestion().options;
    if (t !== 'MULTIPLE') this.markCorrect(Math.max(0, this.qForm.options.findIndex(o => o.correct)));
  }

  protected markCorrect(i: number) {
    if (this.qForm.type === 'MULTIPLE') this.qForm.options[i].correct = !this.qForm.options[i].correct;
    else this.qForm.options.forEach((o, j) => (o.correct = j === i));
  }

  protected addOption() { if (this.qForm.options.length < 8) this.qForm.options.push({ text: '', correct: false }); }
  protected removeOption(i: number) { if (this.qForm.options.length > 2) this.qForm.options.splice(i, 1); }
  protected validQuestion() {
    return this.qForm.text.trim() && this.qForm.options.every(o => o.text.trim()) && this.qForm.options.some(o => o.correct);
  }

  protected saveQuestion() {
    const m = this.qModal();
    const body = { ...this.qForm, points: Number(this.qForm.points) || 1, explanation: this.qForm.explanation?.trim() || null };
    this.api.saveQuestion(body, this.assessmentId(), m === 'new' ? undefined : m!.id).subscribe(() => {
      this.qModal.set(null);
      this.toast.success('Question saved');
      this.load();
    });
  }

  protected deleteQuestion(q: QuestionView) {
    if (!confirm('Delete this question?')) return;
    this.api.deleteQuestion(q.id).subscribe(() => this.load());
  }

  protected template() { this.api.downloadTemplate(); }

  protected importFile(e: Event) {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.api.importQuestions(this.assessmentId(), file).subscribe(r => {
      this.importResult.set(r);
      if (r.imported) { this.toast.success(`Imported ${r.imported} question(s)`); this.load(); }
    });
    input.value = '';
  }

  protected export() {
    const a = this.d()!.assessment;
    this.api.exportResults(a.id, `${a.courseTitle}-${a.title}`.replace(/[^\w-]+/g, '-').toLowerCase());
  }

  private load() {
    this.api.manage(this.assessmentId()).subscribe(d => {
      this.d.set(d);
      const a = d.assessment;
      this.settings = {
        type: a.type, title: a.title, description: a.description, timeLimitMinutes: a.timeLimitMinutes, passMarkPercent: a.passMarkPercent,
        maxAttempts: a.maxAttempts, shuffleQuestions: a.shuffleQuestions, showAnswers: a.showAnswers, published: a.published, lessonId: a.lessonId,
      };
    });
  }

  private blankSettings(): AssessmentRequest {
    return { type: 'QUIZ', title: '', description: null, timeLimitMinutes: null, passMarkPercent: 50, maxAttempts: null,
      shuffleQuestions: true, showAnswers: true, published: false, lessonId: null };
  }

  private blankQuestion(): QuestionRequest {
    return { text: '', type: 'SINGLE', points: 1, explanation: '',
      options: [{ text: '', correct: true }, { text: '', correct: false }, { text: '', correct: false }, { text: '', correct: false }] };
  }
}
