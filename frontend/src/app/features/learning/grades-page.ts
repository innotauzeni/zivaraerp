import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { AuthService } from '../../core/auth.service';
import { BrandingService } from '../../core/branding.service';
import { AssignmentsApi, CourseReport } from '../../data/assignments.api';
import { ReportCardComponent } from '../../shared/report-card.component';
import { UI } from '../../shared/ui';

/** Learning › My grades: every mark across my courses, with a printable report card. */
@Component({
  selector: 'app-grades-page',
  imports: [DatePipe, ReportCardComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="no-print">
        <app-page-header eyebrow="Learning" title="My grades" subtitle="Your quiz, exam and assignment results in every course.">
          <button class="btn btn-outline" type="button" (click)="print()" [disabled]="!reports()?.length"><app-icon name="printer" [size]="16" /> Print report card</button>
        </app-page-header>
      </div>
      <div class="print-only print-head">
        <h1>{{ brand() }} — Report card</h1>
        <p>{{ name() }} · {{ today | date: 'longDate' }}</p>
      </div>
      @if (reports(); as list) {
        <div class="grid-4 stats no-print">
          <app-stat-card label="Courses" [value]="list.length" icon="book-open" />
          <app-stat-card label="Overall" [value]="overall() === null ? '–' : overall() + '%'" icon="graduation-cap" />
          <app-stat-card label="Completed" [value]="completed()" icon="circle-check" />
          <app-stat-card label="Missing work" [value]="missing()" icon="circle-alert" [tone]="missing() ? 'var(--danger)' : 'var(--primary)'" />
        </div>
        <p class="faint small no-print">The overall mark is the average of everything with a result. Work past its due date that was not handed in counts as 0.</p>
        <app-report-card [courses]="list" />
      } @else { <div class="skeleton" style="height:300px"></div> }
    </div>
  `,
  styles: [`
    .stats { margin: 18px 0 8px; }
    .print-only { display: none; }
    @media print { .no-print { display: none !important; } .print-only { display: block; } .print-head h1 { font-size: 1.4rem; margin: 0; } }
  `],
})
export class GradesPage {
  private api = inject(AssignmentsApi);
  private auth = inject(AuthService);
  protected readonly brand = inject(BrandingService).name;
  protected readonly reports = signal<CourseReport[] | null>(null);
  protected readonly today = new Date();
  protected readonly name = computed(() => this.auth.user()?.fullName ?? '');
  protected readonly overall = computed(() => {
    const a = (this.reports() ?? []).map(r => r.average).filter((x): x is number => x !== null);
    return a.length ? Math.round(a.reduce((s, x) => s + x, 0) / a.length) : null;
  });
  protected readonly completed = computed(() => (this.reports() ?? []).filter(r => r.completed).length);
  protected readonly missing = computed(() => (this.reports() ?? []).reduce((s, r) => s + r.missing, 0));

  constructor() { this.api.myGrades().subscribe(r => this.reports.set(r)); }
  protected print() { window.print(); }
}
