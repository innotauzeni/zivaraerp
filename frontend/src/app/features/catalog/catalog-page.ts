import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CatalogApi } from '../../data/catalog.api';
import { EDUCATION_LEVELS } from '../../data/flashcards.api';
import { Category, Course } from '../../core/models';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-catalog-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <section class="hero">
        <div class="hero-text">
          <span class="eyebrow">Explore</span>
          <h1>Find your next skill</h1>
          <p>Hand-picked courses taught by practitioners. Start free or unlock everything with one payment.</p>
          <div class="search input-group">
            <app-icon class="icon-left" name="search" />
            <input class="input" placeholder="Search courses…" [ngModel]="q()" (ngModelChange)="search$.next($event)" />
          </div>
        </div>
        <div class="hero-art"><app-icon name="graduation-cap" [size]="120" [stroke]="1.2" /></div>
      </section>

      <div class="row wrap">
        <button class="chip" [class.active]="categoryId() === null" (click)="pick(null)">All</button>
        @for (c of categories(); track c.id) {
          <button class="chip" [class.active]="categoryId() === c.id" (click)="pick(c.id)">{{ c.name }}</button>
        }
        <span class="spacer"></span>
        <span class="muted small">{{ total() }} course{{ total() === 1 ? '' : 's' }}</span>
      </div>
      <div class="row wrap stages">
        <span class="small muted">Stage:</span>
        <button class="chip" [class.active]="stage() === null" (click)="pickStage(null)">All stages</button>
        @for (s of stages; track s.id) { <button class="chip" [class.active]="stage() === s.id" (click)="pickStage(s.id)">{{ s.short }}</button> }
        <select class="select classpick" [ngModel]="klass()" (ngModelChange)="pickClass($event)" aria-label="Class">
          <option [ngValue]="null">Any class</option>
          @for (g of classGroups; track g) { <optgroup [label]="g">@for (c of classesIn(g); track c.id) { <option [ngValue]="c.id">{{ c.label }}</option> }</optgroup> }
        </select>
      </div>

      @if (loading() && !courses().length) {
        <div class="grid grid-courses">
          @for (i of [1,2,3,4,5,6,7,8]; track i) { <div class="skeleton" style="height:300px"></div> }
        </div>
      } @else if (!courses().length) {
        <div class="card"><app-empty icon="search" title="No courses found" text="Try another search or category." /></div>
      } @else {
        <div class="grid grid-courses">
          @for (c of courses(); track c.id) { <app-course-card [course]="c" /> }
        </div>
        @if (page() + 1 < totalPages()) {
          <div class="row" style="justify-content:center">
            <button class="btn btn-outline" (click)="more()" [disabled]="loading()">{{ loading() ? 'Loading…' : 'Load more' }}</button>
          </div>
        }
      }
    </div>
  `,
  styles: [`
    .stages { margin-top: 8px; gap: 6px; }
    .classpick { width: auto; height: 34px; padding: 0 8px; border-radius: 999px; }
    .hero { position: relative; overflow: hidden; display: flex; align-items: center; gap: 24px; padding: 36px 40px;
      border-radius: var(--radius-lg); color: #fff; background: var(--hero); box-shadow: var(--shadow); }
    .hero-text { flex: 1; display: flex; flex-direction: column; gap: 10px; max-width: 620px; }
    .hero-text h1 { font-size: 2.1rem; font-weight: 800; }
    .hero-text p { opacity: .9; }
    .eyebrow { font-size: .75rem; font-weight: 700; letter-spacing: .1em; text-transform: uppercase; opacity: .85; }
    .search { margin-top: 8px; }
    .search .input { height: 50px; border: 0; font-size: 1rem; box-shadow: var(--shadow); }
    .hero-art { opacity: .25; }
    @media (max-width: 720px) { .hero { padding: 28px 22px; } .hero-art { display: none; } }
  `],
})
export class CatalogPage {
  private catalog = inject(CatalogApi);

  protected readonly categories = signal<Category[]>([]);
  protected readonly courses = signal<Course[]>([]);
  protected readonly q = signal('');
  protected readonly categoryId = signal<number | null>(null);
  protected readonly stage = signal<string | null>(null);
  protected readonly stages = EDUCATION_LEVELS;
  protected readonly klass = signal<string | null>(null);
  protected readonly classGroups = CLASS_GROUPS;
  protected classesIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  protected pickClass(id: string | null) { this.klass.set(id); this.load(true); }
  protected readonly page = signal(0);
  protected readonly totalPages = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly search$ = new Subject<string>();

  constructor() {
    const qp = inject(ActivatedRoute).snapshot.queryParamMap;
    this.q.set(qp.get('q') ?? '');
    this.categoryId.set(qp.get('category') ? Number(qp.get('category')) : null);
    this.stage.set(qp.get('stage'));
    this.catalog.categories().subscribe(c => this.categories.set(c));
    this.search$.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed()).subscribe(q => {
      this.q.set(q);
      this.load(true);
    });
    this.load(true);
  }

  protected pickStage(id: string | null) {
    this.stage.set(id);
    this.load(true);
  }

  protected pick(id: number | null) {
    this.categoryId.set(id);
    this.load(true);
  }

  protected more() {
    this.page.update(p => p + 1);
    this.load(false);
  }

  private load(reset: boolean) {
    if (reset) this.page.set(0);
    this.loading.set(true);
    this.catalog.search({ q: this.q(), categoryId: this.categoryId(), educationLevel: this.stage(), classLevel: this.klass(), page: this.page(), size: 12 }).subscribe({
      next: res => {
        this.courses.update(list => (reset ? res.content : [...list, ...res.content]));
        this.totalPages.set(res.totalPages);
        this.total.set(res.totalElements);
        this.loading.set(false);
      },
      error: () => this.loading.set(false),
    });
  }
}
