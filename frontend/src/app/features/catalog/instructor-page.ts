import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { InstructorProfile } from '../../core/models';
import { CatalogApi } from '../../data/catalog.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

/** Public instructor profile: bio, stats and published courses. */
@Component({
  selector: 'app-instructor-page',
  imports: [AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (p(); as p) {
      <div class="page">
        <section class="card hero">
          <app-avatar [name]="p.fullName" [src]="p.avatarUrl" [size]="112" />
          <div class="stack-sm" style="gap:6px;flex:1;min-width:0">
            <span class="eyebrow">Instructor</span>
            <h1>{{ p.fullName }}</h1>
            @if (p.headline) { <p class="muted" style="font-size:1.05rem">{{ p.headline }}</p> }
            <div class="row wrap" style="gap:22px;margin-top:6px">
              <div class="stack-sm" style="gap:0"><strong class="big">{{ p.students }}</strong><span class="faint small">students</span></div>
              <div class="stack-sm" style="gap:0"><strong class="big">{{ p.courseCount }}</strong><span class="faint small">courses</span></div>
            </div>
          </div>
        </section>
        @if (p.bio) { <section class="card"><h2 style="margin-bottom:8px">About me</h2><p class="bio">{{ p.bio }}</p></section> }
        <h2>Courses by {{ p.fullName.split(' ')[0] }}</h2>
        <div class="grid grid-courses">@for (c of p.courses; track c.id) { <app-course-card [course]="c" /> }</div>
      </div>
    } @else {
      <div class="skeleton" style="height:220px"></div>
    }
  `,
  styles: [`
    .hero { display: flex; gap: 24px; align-items: center; flex-wrap: wrap; }
    .eyebrow { font-size: .75rem; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; color: var(--primary); }
    .big { font-size: 1.5rem; font-weight: 800; }
    .bio { white-space: pre-line; color: var(--text-muted); line-height: 1.7; }
  `],
})
export class InstructorPage {
  private catalog = inject(CatalogApi);
  readonly id = input.required<string>();
  protected readonly p = signal<InstructorProfile | null>(null);

  constructor() {
    effect(() => this.catalog.instructor(Number(this.id())).subscribe(p => this.p.set(p)));
  }
}
