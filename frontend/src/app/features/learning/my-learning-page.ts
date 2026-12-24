import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Enrollment } from '../../core/models';
import { LearningApi } from '../../data/learning.api';
import { UI } from '../../shared/ui';

type Filter = 'all' | 'progress' | 'done';

@Component({
  selector: 'app-my-learning-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header title="My learning" subtitle="Pick up right where you left off.">
        <div class="tabs">
          <button class="tab" [class.active]="filter() === 'all'" (click)="filter.set('all')">All ({{ list().length }})</button>
          <button class="tab" [class.active]="filter() === 'progress'" (click)="filter.set('progress')">In progress</button>
          <button class="tab" [class.active]="filter() === 'done'" (click)="filter.set('done')">Completed</button>
        </div>
      </app-page-header>

      @if (loaded() && !shown().length) {
        <div class="card">
          <app-empty icon="book-open" title="No courses here yet" text="Courses you enroll in or buy will show up here.">
            <a class="btn btn-primary" routerLink="/courses">Browse courses</a>
          </app-empty>
        </div>
      }
      <div class="grid grid-courses">
        @for (e of shown(); track e.id) {
          <a class="lc" [routerLink]="['/learn', e.course.id]">
            <div class="thumb">
              @if (e.course.thumbnailUrl) { <img [src]="e.course.thumbnailUrl" alt="" /> } @else { <app-icon name="graduation-cap" [size]="34" /> }
              @if (e.completedAt) { <span class="badge success done"><app-icon name="trophy" [size]="13" /> Completed</span> }
            </div>
            <div class="lc-body">
              <h3 class="truncate">{{ e.course.title }}</h3>
              <span class="faint small">{{ e.course.instructorName }}</span>
              <app-progress [value]="e.progress.percent" />
              <span class="faint small">{{ e.progress.completedLessons }} of {{ e.progress.totalLessons }} lessons ·
                {{ e.lastAccessedAt ? 'opened ' + (e.lastAccessedAt | ago) : 'not started' }}</span>
            </div>
          </a>
        }
      </div>
    </div>
  `,
  styles: [`
    .lc { display: flex; flex-direction: column; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius);
      overflow: hidden; color: inherit; transition: transform .2s var(--ease), box-shadow .2s; }
    .lc:hover { text-decoration: none; transform: translateY(-3px); box-shadow: var(--shadow); }
    .thumb { position: relative; aspect-ratio: 16/9; display: grid; place-items: center; color: #fff; background: var(--hero); }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .done { position: absolute; top: 10px; left: 10px; }
    .lc-body { padding: 14px 16px 16px; display: flex; flex-direction: column; gap: 8px; }
  `],
})
export class MyLearningPage {
  protected readonly list = signal<Enrollment[]>([]);
  protected readonly loaded = signal(false);
  protected readonly filter = signal<Filter>('all');
  protected readonly shown = computed(() => {
    const f = this.filter();
    return this.list().filter(e => f === 'all' || (f === 'done' ? !!e.completedAt : !e.completedAt));
  });

  constructor() {
    inject(LearningApi).myLearning().subscribe(l => { this.list.set(l); this.loaded.set(true); });
  }
}
