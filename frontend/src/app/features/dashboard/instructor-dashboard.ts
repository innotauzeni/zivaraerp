import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InstructorDashboard } from '../../core/models';
import { AdminApi } from '../../data/admin.api';
import { formatMoney } from '../../shared/format';
import { BarChartComponent, UI } from '../../shared/ui';

@Component({
  selector: 'app-instructor-dashboard',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (d(); as d) {
      <div class="stack">
        <div class="grid grid-4">
          <app-stat-card label="Available balance" [value]="money(d.earnings.availableBalance)" icon="wallet" tone="var(--success)"
                         [hint]="'Lifetime ' + money(d.earnings.lifetimeNet)" />
          <app-stat-card label="Students" [value]="d.totalStudents" icon="users" [hint]="'+' + d.newStudents30d + ' in the last 30 days'" />
          <app-stat-card label="Sales" [value]="d.earnings.salesCount" icon="shopping-bag" tone="var(--accent)"
                         [hint]="'You keep ' + d.earnings.sharePercent + '% of each sale'" />
          <app-stat-card label="Courses" [value]="d.publishedCourses" icon="presentation" tone="var(--warning)"
                         [hint]="d.draftCourses + ' draft' + (d.draftCourses === 1 ? '' : 's')" />
        </div>

        <section class="card">
          <div class="card-head">
            <h2>Earnings · last 12 months</h2>
            <a class="btn btn-sm btn-outline" routerLink="/instructor/earnings">Details</a>
          </div>
          <app-bar-chart [data]="chart()" ariaLabel="Monthly net earnings" />
        </section>

        <div class="grid grid-2">
          <section class="card">
            <div class="card-head"><h2>Top courses</h2><a routerLink="/instructor/courses" class="small">Manage</a></div>
            @for (c of d.topCourses; track c.courseId) {
              <div class="kv">
                <a [routerLink]="['/instructor/courses', c.courseId]" class="truncate">{{ c.title }}</a>
                <span class="muted small">{{ c.students }} students · <strong class="text">{{ c.net | money }}</strong></span>
              </div>
            } @empty {
              <app-empty icon="presentation" title="No courses yet" text="Create your first course and start earning.">
                <a class="btn btn-primary" routerLink="/instructor/courses/new">Create course</a>
              </app-empty>
            }
          </section>

          <section class="card">
            <div class="card-head"><h2>New students</h2></div>
            @for (e of d.recentEnrollments; track $index) {
              <div class="kv">
                <span class="row"><span class="avatar">{{ e.studentName | initials }}</span>
                  <span class="stack-sm" style="gap:0"><strong>{{ e.studentName }}</strong><span class="faint small truncate">{{ e.courseTitle }}</span></span>
                </span>
                <span class="faint small">{{ e.enrolledAt | ago }}</span>
              </div>
            } @empty {
              <p class="muted small">No enrollments yet.</p>
            }
          </section>
        </div>
      </div>
    } @else {
      <div class="grid grid-4">@for (i of [1,2,3,4]; track i) { <div class="skeleton" style="height:96px"></div> }</div>
    }
  `,
})
export class InstructorDashboardComponent {
  protected readonly d = signal<InstructorDashboard | null>(null);
  protected readonly chart = computed(() => BarChartComponent.monthly(this.d()?.earnings.monthly ?? [], 'net'));
  protected readonly money = (v: number) => formatMoney(v);

  constructor() {
    inject(AdminApi).instructorDashboard().subscribe(d => this.d.set(d));
  }
}
