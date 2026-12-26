import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { FlashcardsApi } from '../../data/flashcards.api';
import { AuthService } from '../../core/auth.service';
import { storage } from '../../core/storage';
import { UI } from '../../shared/ui';
import { AdminDashboardComponent } from './admin-dashboard';
import { InstructorDashboardComponent } from './instructor-dashboard';
import { LearnerDashboardComponent } from './learner-dashboard';

type View = 'learner' | 'instructor' | 'admin';

/** One dashboard route; shows a tab per role the user has (by permission). */
@Component({
  selector: 'app-dashboard-page',
  imports: [LearnerDashboardComponent, InstructorDashboardComponent, AdminDashboardComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header [eyebrow]="greeting()" [title]="'Hi, ' + firstName() + ' 👋'" subtitle="Here's what's happening today.">
        @if (views().length > 1) {
          <div class="tabs">
            @for (v of views(); track v.id) {
              <button class="tab" [class.active]="view() === v.id" (click)="select(v.id)">
                <app-icon [name]="v.icon" [size]="16" /> {{ v.label }}
              </button>
            }
          </div>
        }
      </app-page-header>

      @switch (view()) {
        @case ('admin') { <app-admin-dashboard /> }
        @case ('instructor') { <app-instructor-dashboard /> }
        @default { <app-learner-dashboard /> }
      }
    </div>
  `,
})
export class DashboardPage {
  private auth = inject(AuthService);

  protected readonly views = computed(() => {
    const all: { id: View; label: string; icon: string; perm: string }[] = [
      { id: 'admin', label: 'Admin', icon: 'shield', perm: 'reports.view' },
      { id: 'instructor', label: 'Teaching', icon: 'presentation', perm: 'earnings.view_own' },
      { id: 'learner', label: 'Learning', icon: 'book-open', perm: 'learning.view' },
    ];
    return all.filter(v => this.auth.can(v.perm));
  });

  private readonly chosen = signal<View | null>(storage.get('dashboard.view') as View | null);
  protected readonly view = computed<View>(() => {
    const ids = this.views().map(v => v.id);
    const c = this.chosen();
    return c && ids.includes(c) ? c : ids[0] ?? 'learner';
  });

  protected readonly firstName = computed(() => this.auth.user()?.fullName.split(' ')[0] ?? '');
  protected readonly greeting = computed(() => {
    const h = new Date().getHours();
    return h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening';
  });

  constructor() {
    const router = inject(Router);
    if (!this.views().length && this.auth.can('children.view')) void router.navigateByUrl('/parent/children', { replaceUrl: true });
    else if (this.views().length === 1 && this.views()[0].id === 'learner') {
      inject(FlashcardsApi).learningProfile().subscribe({ next: p => { if (p.kidsMode) void router.navigateByUrl('/kids', { replaceUrl: true }); }, error: () => {} });
    }
  }

  protected select(v: View) {
    this.chosen.set(v);
    storage.set('dashboard.view', v);
  }
}
