import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LearnerDashboard } from '../../core/models';
import { AdminApi } from '../../data/admin.api';
import { formatDuration } from '../../shared/format';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-learner-dashboard',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (d(); as d) {
      <div class="stack">
        <div class="grid grid-4">
          <app-stat-card label="Enrolled courses" [value]="d.enrolledCount" icon="book-open" />
          <app-stat-card label="In progress" [value]="d.inProgressCount" icon="trending-up" tone="var(--accent)" />
          <app-stat-card label="Completed" [value]="d.completedCount" icon="trophy" tone="var(--success)" />
          <app-stat-card label="Time learned" [value]="time(d.learningSeconds)" icon="clock" tone="var(--warning)"
                         [hint]="d.lessonsCompleted + ' lessons finished'" />
        </div>

        <div class="split">
          <section class="card">
            <div class="card-head"><h2>Continue learning</h2><a routerLink="/my-learning" class="small">View all</a></div>
            @for (e of d.continueLearning; track e.id) {
              <a class="cont" [routerLink]="['/learn', e.course.id]">
                <div class="thumb">
                  @if (e.course.thumbnailUrl) { <img [src]="e.course.thumbnailUrl" alt="" /> } @else { <app-icon name="graduation-cap" /> }
                </div>
                <div class="cont-body">
                  <strong class="truncate">{{ e.course.title }}</strong>
                  <span class="faint small">{{ e.course.instructorName }} · {{ e.progress.completedLessons }}/{{ e.progress.totalLessons }} lessons</span>
                  <app-progress [value]="e.progress.percent" />
                </div>
                <span class="btn btn-sm btn-primary"><app-icon name="play" [size]="14" /> Resume</span>
              </a>
            } @empty {
              <app-empty icon="sparkles" title="Nothing in progress" text="Pick a course and start learning today.">
                <a class="btn btn-primary" routerLink="/courses">Browse courses</a>
              </app-empty>
            }
          </section>

          <section class="card">
            <div class="card-head"><h2>Recent purchases</h2><a routerLink="/purchases" class="small">History</a></div>
            @for (o of d.recentOrders; track o.reference) {
              <div class="kv">
                <div class="stack-sm" style="gap:2px">
                  <span class="mono small">{{ o.reference }}</span>
                  <span class="faint small">{{ o.createdAt | ago }}</span>
                </div>
                <div class="stack-sm" style="gap:2px;align-items:flex-end">
                  <strong>{{ o.total | money: o.currency }}</strong>
                  <span class="badge" [class]="'badge ' + (o.status | tone)">{{ o.status }}</span>
                </div>
              </div>
            } @empty {
              <p class="muted small">No purchases yet.</p>
            }
          </section>
        </div>
      </div>
    } @else {
      <div class="grid grid-4">@for (i of [1,2,3,4]; track i) { <div class="skeleton" style="height:96px"></div> }</div>
    }
  `,
  styles: [`
    .cont { display: flex; align-items: center; gap: 14px; padding: 12px; margin: 0 -12px; border-radius: 12px; color: inherit; }
    .cont:hover { background: var(--surface-2); text-decoration: none; }
    .thumb { width: 96px; aspect-ratio: 16/9; border-radius: 10px; overflow: hidden; flex: none; display: grid; place-items: center; background: var(--hero); color: #fff; }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .cont-body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 6px; }
  `],
})
export class LearnerDashboardComponent {
  protected readonly d = signal<LearnerDashboard | null>(null);
  protected readonly time = formatDuration;

  constructor() {
    inject(AdminApi).learnerDashboard().subscribe(d => this.d.set(d));
  }
}
