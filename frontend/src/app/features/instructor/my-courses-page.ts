import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Course } from '../../core/models';
import { CatalogApi } from '../../data/catalog.api';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-my-courses-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="My courses" [subtitle]="published() + ' published · ' + drafts() + ' draft'">
        @if (auth.can('courses.create')) {
          <a class="btn btn-primary" routerLink="/instructor/courses/new"><app-icon name="plus" /> New course</a>
        }
      </app-page-header>

      @if (loaded() && !courses().length) {
        <div class="card">
          <app-empty icon="presentation" title="Create your first course" text="Share what you know. Add lessons, upload videos and publish when ready.">
            <a class="btn btn-primary" routerLink="/instructor/courses/new"><app-icon name="plus" /> New course</a>
          </app-empty>
        </div>
      }
      <div class="grid grid-courses">
        @for (c of courses(); track c.id) {
          <app-course-card [course]="c" [link]="['/instructor/courses', c.id]" [showStatus]="true" />
        }
      </div>
    </div>
  `,
})
export class MyCoursesPage {
  protected auth = inject(AuthService);
  protected readonly courses = signal<Course[]>([]);
  protected readonly loaded = signal(false);
  protected readonly published = computed(() => this.courses().filter(c => c.status === 'PUBLISHED').length);
  protected readonly drafts = computed(() => this.courses().length - this.published());

  constructor() {
    inject(CatalogApi).mine().subscribe(p => { this.courses.set(p.content); this.loaded.set(true); });
  }
}
