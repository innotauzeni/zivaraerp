import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Course, CourseStatus } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-admin-courses-page',
  imports: [FormsModule, RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="All courses" [subtitle]="total() + ' courses'">
        <div class="input-group" style="width:240px">
          <app-icon class="icon-left" name="search" [size]="16" />
          <input class="input" placeholder="Search title" (input)="search$.next($any($event.target).value)" />
        </div>
        <div class="tabs">
          <button class="tab" [class.active]="status() === null" (click)="setStatus(null)">All</button>
          <button class="tab" [class.active]="status() === 'PUBLISHED'" (click)="setStatus('PUBLISHED')">Published</button>
          <button class="tab" [class.active]="status() === 'DRAFT'" (click)="setStatus('DRAFT')">Draft</button>
        </div>
      </app-page-header>

      <div class="card pad-0">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Course</th><th>Instructor</th><th>Category</th><th>Price</th><th>Status</th><th></th></tr></thead>
            <tbody>
              @for (c of courses(); track c.id) {
                <tr>
                  <td><div class="row"><div class="mini">@if (c.thumbnailUrl) { <img [src]="c.thumbnailUrl" alt="" /> }</div>
                    <a [routerLink]="['/courses', c.id]" class="strong">{{ c.title }}</a></div></td>
                  <td class="small">{{ c.instructor.fullName }}</td>
                  <td><span class="badge">{{ c.category.name }}</span></td>
                  <td class="strong">{{ c.price > 0 ? (c.price | money) : 'Free' }}</td>
                  <td><span class="badge" [class]="'badge ' + (c.status | tone)">{{ c.status }}</span></td>
                  <td class="right" style="white-space:nowrap">
                    <a class="btn btn-ghost btn-icon btn-sm" [routerLink]="['/instructor/courses', c.id]" aria-label="Edit"><app-icon name="pencil" [size]="16" /></a>
                    <button class="btn btn-outline btn-sm" (click)="toggle(c)">{{ c.status === 'PUBLISHED' ? 'Unpublish' : 'Publish' }}</button>
                  </td>
                </tr>
              } @empty { <tr><td colspan="6"><app-empty icon="layers" title="No courses match" /></td></tr> }
            </tbody>
          </table>
        </div>
        @if (totalPages() > 1) {
          <div class="row pager">
            <button class="btn btn-outline btn-sm" [disabled]="page() === 0" (click)="go(-1)">Previous</button>
            <span class="muted small">Page {{ page() + 1 }} of {{ totalPages() }}</span>
            <button class="btn btn-outline btn-sm" [disabled]="page() + 1 >= totalPages()" (click)="go(1)">Next</button>
          </div>
        }
      </div>
    </div>
  `,
  styles: [`
    .mini { width: 64px; aspect-ratio: 16/9; border-radius: 8px; overflow: hidden; flex: none; background: var(--hero); }
    .mini img { width: 100%; height: 100%; object-fit: cover; }
    .pager { justify-content: center; padding: 14px; border-top: 1px solid var(--border); }
  `],
})
export class AdminCoursesPage {
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  protected readonly courses = signal<Course[]>([]);
  protected readonly status = signal<CourseStatus | null>(null);
  protected readonly page = signal(0);
  protected readonly totalPages = signal(1);
  protected readonly total = signal(0);
  protected readonly search$ = new Subject<string>();
  private q = '';

  constructor() {
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.q = q; this.page.set(0); this.load(); });
    this.load();
  }

  protected setStatus(s: CourseStatus | null) { this.status.set(s); this.page.set(0); this.load(); }
  protected go(step: number) { this.page.update(p => p + step); this.load(); }

  protected toggle(c: Course) {
    this.catalog.setPublished(c.id, c.status !== 'PUBLISHED').subscribe(u => {
      this.courses.update(list => list.map(x => (x.id === u.id ? u : x)));
      this.toast.success(u.status === 'PUBLISHED' ? 'Published' : 'Unpublished');
    });
  }

  private load() {
    this.catalog.adminCourses({ q: this.q, status: this.status(), page: this.page(), size: 20 }).subscribe(p => {
      this.courses.set(p.content);
      this.total.set(p.totalElements);
      this.totalPages.set(Math.max(1, p.totalPages));
    });
  }
}
