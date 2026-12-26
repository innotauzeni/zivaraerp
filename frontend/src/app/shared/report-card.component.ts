import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { CourseReport, ReportItem } from '../data/assignments.api';
import { IconComponent } from './icon.component';

/** One learner's results across their courses: progress, overall mark, every quiz, exam and assignment. Printable. */
@Component({
  selector: 'app-report-card',
  imports: [DatePipe, RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="report">
      @if (!courses().length) {
        <p class="muted">No courses yet.</p>
      }
      @for (c of courses(); track c.courseId) {
        <section class="card course">
          <header>
            <div class="t">
              <h3>{{ c.courseTitle }}</h3>
              <span class="faint small">Teacher: {{ c.instructorName }}</span>
            </div>
            <div class="mark" [class]="tone(c.average)">
              <strong>{{ c.average === null ? '–' : c.average + '%' }}</strong><span>overall</span>
            </div>
          </header>
          <div class="bar"><span [style.width.%]="c.progress"></span></div>
          <div class="meta small">
            <span>{{ c.progress }}% of lessons done</span>
            @if (c.completed) { <span class="badge success"><app-icon name="circle-check" [size]="12" /> Completed {{ c.completedAt | date: 'mediumDate' }}</span> }
            @if (c.certificateCode) { <a class="badge primary" [routerLink]="['/verify', c.certificateCode]"><app-icon name="award" [size]="12" /> Certificate</a> }
            @if (c.missing) { <span class="badge danger">{{ c.missing }} missing</span> }
          </div>
          @if (c.items.length) {
            <table class="items">
              <thead><tr><th>Work</th><th>Type</th><th class="num">Result</th><th>Status</th></tr></thead>
              <tbody>
                @for (i of c.items; track i.kind + i.id) {
                  <tr>
                    <td>{{ i.title }}
                      @if (i.feedback) { <div class="fb small">“{{ i.feedback }}”</div> }
                      @if (i.dueAt && i.status === 'NONE') { <div class="faint small">Due {{ i.dueAt | date: 'd MMM, HH:mm' }}</div> }
                    </td>
                    <td class="small muted">{{ kind(i) }}</td>
                    <td class="num">{{ result(i) }}</td>
                    <td><span class="badge" [class]="statusTone(i.status)">{{ statusLabel(i.status) }}</span></td>
                  </tr>
                }
              </tbody>
            </table>
          } @else { <p class="faint small">No quizzes, exams or assignments in this course yet.</p> }
        </section>
      }
    </div>
  `,
  styles: [`
    .report { display: flex; flex-direction: column; gap: 14px; }
    .course { display: flex; flex-direction: column; gap: 10px; break-inside: avoid; }
    header { display: flex; gap: 12px; align-items: flex-start; }
    .t { flex: 1; min-width: 0; }
    h3 { margin: 0 0 2px; font-size: 1.02rem; }
    .mark { display: flex; flex-direction: column; align-items: center; min-width: 74px; padding: 6px 10px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .mark strong { font-size: 1.3rem; line-height: 1.1; }
    .mark span { font-size: .7rem; color: var(--text-muted); }
    .mark.good strong { color: var(--success); } .mark.mid strong { color: var(--warning); } .mark.low strong { color: var(--danger); }
    .bar { height: 6px; border-radius: 999px; background: var(--surface-3); overflow: hidden; }
    .bar span { display: block; height: 100%; background: var(--primary); }
    .meta { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; color: var(--text-muted); }
    .meta a { text-decoration: none; }
    .items { width: 100%; border-collapse: collapse; font-size: .9rem; }
    .items th { text-align: left; font-size: .74rem; text-transform: uppercase; letter-spacing: .04em; color: var(--text-muted); padding: 6px 8px; border-bottom: 1px solid var(--border); }
    .items td { padding: 8px; border-bottom: 1px solid var(--border); vertical-align: top; }
    .items .num { text-align: right; white-space: nowrap; font-variant-numeric: tabular-nums; }
    .fb { margin-top: 3px; color: var(--text-muted); font-style: italic; }
    @media print { .course { box-shadow: none; border: 1px solid #ccc; } .bar span { background: #555 !important; } }
  `],
})
export class ReportCardComponent {
  readonly courses = input.required<CourseReport[]>();

  protected tone(v: number | null) { return v === null ? '' : v >= 70 ? 'good' : v >= 50 ? 'mid' : 'low'; }
  protected kind(i: ReportItem) { return i.kind === 'ASSIGNMENT' ? 'Assignment' : i.kind === 'EXAM' ? 'Exam' : 'Quiz'; }
  protected result(i: ReportItem) {
    if (i.kind === 'ASSIGNMENT' && i.points !== null) return `${i.points}/${i.maxPoints} (${i.percent}%)`;
    return i.percent === null ? '–' : i.percent + '%';
  }
  protected statusLabel(s: string) {
    return ({ PASSED: 'Passed', FAILED: 'Not passed', GRADED: 'Marked', SUBMITTED: 'Handed in', LATE: 'Handed in late', MISSING: 'Missing', NONE: 'Not done' } as Record<string, string>)[s] ?? s;
  }
  protected statusTone(s: string) {
    return ({ PASSED: 'success', GRADED: 'success', FAILED: 'danger', MISSING: 'danger', SUBMITTED: 'info', LATE: 'warning' } as Record<string, string>)[s] ?? '';
  }
}
