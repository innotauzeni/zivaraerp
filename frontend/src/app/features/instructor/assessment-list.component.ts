import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AssessmentSummary } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { ContentApi } from '../../data/content.api';
import { UI } from '../../shared/ui';

/** Quizzes & exams table. With courseId: one course (+ "New exam"); without: all of the instructor's courses. */
@Component({
  selector: 'app-assessment-list',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack">
      @if (courseId()) {
        <div class="row wrap">
          <p class="muted small" style="flex:1">Quizzes are lessons of type “Quiz” in the curriculum. The final exam is required for the certificate.</p>
          <button class="btn btn-primary" (click)="newExam()"><app-icon name="plus" /> New final exam</button>
        </div>
      }
      <div class="card pad-0">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Title</th>@if (!courseId()) { <th>Course</th> }<th>Type</th><th>Questions</th><th>Learners</th><th>Avg</th><th>Pass rate</th><th>Status</th><th></th></tr></thead>
            <tbody>
              @for (a of items(); track a.id) {
                <tr>
                  <td><a class="strong" [routerLink]="['/instructor/assessments', a.id]">{{ a.title }}</a>
                    @if (a.timeLimitMinutes) { <br /><span class="faint small">{{ a.timeLimitMinutes }} min · pass {{ a.passMarkPercent }}%</span> }
                    @else { <br /><span class="faint small">untimed · pass {{ a.passMarkPercent }}%</span> }</td>
                  @if (!courseId()) { <td class="small">{{ a.courseTitle }}</td> }
                  <td><span class="badge" [class.warning]="a.type === 'EXAM'" [class.info]="a.type === 'QUIZ'">{{ a.type === 'EXAM' ? 'Exam' : 'Quiz' }}</span></td>
                  <td>{{ a.questionCount }} <span class="faint small">({{ a.totalPoints }} pts)</span></td>
                  <td>{{ a.learners }}</td>
                  <td>{{ a.averagePercent !== null ? a.averagePercent + '%' : '—' }}</td>
                  <td>{{ a.passRate !== null ? a.passRate + '%' : '—' }}</td>
                  <td><span class="badge" [class.success]="a.published">{{ a.published ? 'Published' : 'Draft' }}</span></td>
                  <td class="right" style="white-space:nowrap">
                    @if (a.learners) { <button class="btn btn-ghost btn-icon btn-sm" (click)="export(a)" title="Export marks (Excel)"><app-icon name="file-spreadsheet" [size]="16" /></button> }
                    <a class="btn btn-outline btn-sm" [routerLink]="['/instructor/assessments', a.id]">Open</a>
                  </td>
                </tr>
              } @empty {
                <tr><td colspan="9"><app-empty icon="clipboard-check" title="No quizzes or exams yet"
                  text="Add a lesson of type Quiz to the curriculum, or create a final exam." /></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>
    </div>
  `,
})
export class AssessmentListComponent {
  private api = inject(ContentApi);
  private router = inject(Router);
  private toast = inject(ToastService);
  readonly courseId = input<number | null>(null);
  protected readonly items = signal<AssessmentSummary[]>([]);

  constructor() {
    effect(() => {
      const id = this.courseId();
      (id ? this.api.courseAssessments(id) : this.api.myAssessments()).subscribe(a => this.items.set(a));
    });
  }

  protected newExam() {
    this.api.createAssessment(this.courseId()!, {
      type: 'EXAM', title: 'Final exam', description: null, timeLimitMinutes: 30, passMarkPercent: 60, maxAttempts: 3,
      shuffleQuestions: true, showAnswers: false, published: false, lessonId: null,
    }).subscribe(a => { this.toast.success('Exam created — add questions'); this.router.navigate(['/instructor/assessments', a.id]); });
  }

  protected export(a: AssessmentSummary) {
    this.api.exportResults(a.id, a.title.replace(/[^\w-]+/g, '-').toLowerCase());
  }
}

@Component({
  selector: 'app-assessments-page',
  imports: [AssessmentListComponent, ...UI],
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="Quizzes & exams" subtitle="Questions, results and marks across your courses." />
      <app-assessment-list />
    </div>
  `,
})
export class AssessmentsPage {}
