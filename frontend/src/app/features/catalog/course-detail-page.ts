import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { CoinsApi } from '../../data/coins.api';
import { Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { CartStore } from '../../core/cart.store';
import { Course, Curriculum, Lesson } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { LearningApi } from '../../data/learning.api';
import { CurriculumListComponent } from '../../shared/curriculum-list.component';
import { LessonViewerComponent } from '../../shared/lesson-viewer.component';
import { UI } from '../../shared/ui';
import { CourseReviewsComponent } from './course-reviews.component';

@Component({
  selector: 'app-course-detail-page',
  imports: [RouterLink, CurriculumListComponent, LessonViewerComponent, CourseReviewsComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (course(); as c) {
      <div class="page">
        <section class="hero">
          <div class="hero-main">
            <a class="back" routerLink="/courses"><app-icon name="arrow-left" [size]="16" /> All courses</a>
            <span class="badge">{{ c.category.name }}</span>
            <h1>{{ c.title }}</h1>
            <p class="lead">{{ c.description }}</p>
            <div class="row wrap meta">
              <a class="row inst" [routerLink]="['/instructors', c.instructor.id]"><span class="avatar sm">{{ c.instructor.fullName | initials }}</span> {{ c.instructor.fullName }}</a>
              <span class="row"><app-icon name="signal" [size]="16" /> {{ c.level | level }}</span>
              @if (c.rating) { <span class="row"><strong style="color:#ffd27a">{{ c.rating }}</strong> <app-stars [value]="c.rating" [size]="14" /> ({{ c.ratingCount }})</span> }
              @if (c.students) { <span class="row"><app-icon name="users" [size]="16" /> {{ c.students }} students</span> }
              @if (curriculum(); as cur) {
                <span class="row"><app-icon name="book-open" [size]="16" /> {{ cur.lessonCount }} lessons</span>
                <span class="row"><app-icon name="clock" [size]="16" /> {{ cur.durationSeconds | duration }}</span>
              }
            </div>
          </div>
        </section>

        <div class="split">
          <div class="card pad-0">
            <div class="card-head pad"><h2>Course content</h2></div>
            @if (curriculum(); as cur) {
              <app-curriculum-list [curriculum]="cur" (select)="preview.set($event)" />
            }
          </div>

          <aside class="card buy">
            <div class="thumb">
              @if (c.thumbnailUrl) { <img [src]="c.thumbnailUrl" [alt]="c.title" /> }
              @else { <div class="thumb-ph"><app-icon name="graduation-cap" [size]="40" /></div> }
            </div>
            <div class="price">{{ c.price > 0 ? (c.price | money) : 'Free' }}</div>

            @if (canEdit()) {
              <a class="btn btn-primary btn-lg btn-block" [routerLink]="['/instructor/courses', c.id]"><app-icon name="pencil" /> Edit course</a>
              <a class="btn btn-outline btn-block" [routerLink]="['/learn', c.id]"><app-icon name="eye" /> Preview as learner</a>
            } @else if (enrolled()) {
              <a class="btn btn-primary btn-lg btn-block" [routerLink]="['/learn', c.id]"><app-icon name="play" /> Continue learning</a>
              @if (progress() !== null) { <app-progress [value]="progress()!" /> }
            } @else if (!auth.isLoggedIn()) {
              <a class="btn btn-primary btn-lg btn-block" routerLink="/login" [queryParams]="{ returnUrl: '/courses/' + c.id }">Sign in to enroll</a>
            } @else if (plan()) {
              <div class="plan-note"><app-icon name="building-2" [size]="16" /> Included in {{ plan() }}'s plan</div>
              <button class="btn btn-primary btn-lg btn-block" (click)="enroll()" [disabled]="busy()"><app-icon name="sparkles" /> Start learning</button>
            } @else if (c.price <= 0) {
              <button class="btn btn-primary btn-lg btn-block" (click)="enroll()" [disabled]="busy()"><app-icon name="sparkles" /> Enroll for free</button>
            } @else if (cart.courseIds().has(c.id)) {
              <a class="btn btn-primary btn-lg btn-block" routerLink="/cart"><app-icon name="shopping-cart" /> Go to cart</a>
            } @else {
              <button class="btn btn-primary btn-lg btn-block" (click)="buyNow()" [disabled]="busy()"><app-icon name="zap" /> Buy now</button>
              <button class="btn btn-outline btn-block" (click)="addToCart()" [disabled]="busy()"><app-icon name="shopping-cart" /> Add to cart</button>
              @if (coinRate()) { <button class="btn btn-ghost btn-block" (click)="buyWithCoins()" [disabled]="busy()">🪙 Buy with {{ coinPrice() }} coins</button> }
            }
            @if (auth.isLoggedIn() && coinRate() && c.instructor.id !== auth.user()?.id) {
              <button class="btn btn-ghost btn-sm btn-block" type="button" (click)="tip()">🪙 Tip {{ c.instructor.fullName.split(' ')[0] }}</button>
            }
            <ul class="list-reset perks">
              <li><app-icon name="infinity" [size]="16" /> Lifetime access</li>
              <li><app-icon name="smartphone" [size]="16" /> Pay with EcoCash, OneMoney or card</li>
              <li><app-icon name="trophy" [size]="16" /> Track your progress</li>
            </ul>
          </aside>
        </div>
        <app-course-reviews [courseId]="c.id" [canManage]="canEdit()" />
      </div>

      <app-modal [title]="preview()?.title ?? ''" [open]="!!preview()" (closed)="preview.set(null)" [width]="820">
        @if (preview(); as l) { <app-lesson-viewer [lesson]="l" /> }
      </app-modal>
    } @else {
      <div class="skeleton" style="height:260px"></div>
    }
  `,
  styles: [`
    .hero { padding: 32px 36px; border-radius: var(--radius-lg); color: #fff; background: var(--hero); box-shadow: var(--shadow); }
    .hero-main { display: flex; flex-direction: column; gap: 12px; align-items: flex-start; max-width: 760px; }
    .hero .badge { background: rgba(255,255,255,.2); color: #fff; }
    .hero h1 { font-size: 2rem; font-weight: 800; }
    .lead { opacity: .92; white-space: pre-line; }
    .back { color: #fff; opacity: .85; display: inline-flex; align-items: center; gap: 6px; font-size: .88rem; }
    .meta { gap: 18px; font-size: .9rem; opacity: .95; }
    .inst { color: #fff; }
    .avatar.sm { width: 26px; height: 26px; font-size: .7rem; background: rgba(255,255,255,.25); }
    .pad { padding: 18px 20px 0; margin-bottom: 12px; }
    .buy { position: sticky; top: calc(var(--topbar-h) + 16px); display: flex; flex-direction: column; gap: 12px; }
    .thumb { aspect-ratio: 16 / 9; border-radius: var(--radius-sm); overflow: hidden; background: var(--surface-2); }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .thumb-ph { width: 100%; height: 100%; display: grid; place-items: center; color: #fff; background: var(--hero); }
    .price { font-size: 1.9rem; font-weight: 800; letter-spacing: -.02em; }
    .perks { display: flex; flex-direction: column; gap: 8px; margin-top: 6px; font-size: .86rem; color: var(--text-muted); }
    .perks li { display: flex; align-items: center; gap: 8px; }
    .plan-note { display: flex; align-items: center; gap: 8px; padding: 10px 12px; border-radius: 10px; background: var(--success-soft); color: var(--success); font-weight: 600; font-size: .88rem; }
  `],
})
export class CourseDetailPage {
  protected auth = inject(AuthService);
  protected cart = inject(CartStore);
  private catalog = inject(CatalogApi);
  private learning = inject(LearningApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  readonly id = input.required<string>();
  protected readonly course = signal<Course | null>(null);
  private coins = inject(CoinsApi);
  protected readonly coinRate = signal(0);
  protected readonly coinPrice = computed(() => Math.ceil((this.course()?.price ?? 0) * this.coinRate()));
  protected readonly curriculum = signal<Curriculum | null>(null);
  protected readonly preview = signal<Lesson | null>(null);
  protected readonly busy = signal(false);
  /** Organisation whose subscription includes this course (if any). */
  protected readonly plan = signal<string | null>(null);
  protected readonly enrolled = computed(() => this.curriculum()?.enrolled ?? false);
  protected readonly progress = computed(() => this.curriculum()?.progressPercent ?? null);
  protected readonly canEdit = computed(() => {
    const c = this.course(), u = this.auth.user();
    return !!c && !!u && (c.instructor.id === u.id || this.auth.can('courses.manage_all'));
  });

  constructor() {
    this.coins.packs().subscribe({ next: p => this.coinRate.set(p.settings.enabled ? p.settings.coinsPerUnit : 0), error: () => {} });
    effect(() => {
      const id = Number(this.id());
      forkJoin([this.catalog.course(id), this.catalog.curriculum(id)]).subscribe(([c, cur]) => {
        this.course.set(c);
        this.curriculum.set(cur);
        if (this.auth.isLoggedIn() && !cur.enrolled && c.price > 0) {
          this.learning.status(id).subscribe(s => this.plan.set(s.includedInPlan));
        }
      });
    });
  }

  protected buyWithCoins() {
    const c = this.course();
    if (!c || !confirm(`Buy "${c.title}" for ${this.coinPrice()} coins?`)) return;
    this.busy.set(true);
    this.coins.buyCourse(c.id).subscribe({
      next: r => { this.busy.set(false); this.toast.success(`Enrolled! ${r.balance} coins left`); void this.router.navigate(['/learn', c.id]); },
      error: e => { this.busy.set(false); if (e?.status === 402) void this.router.navigate(['/wallet']); },
    });
  }

  protected tip() {
    const c = this.course();
    if (!c) return;
    const v = prompt(`How many coins would you like to send ${c.instructor.fullName}?`, '50');
    const n = Number(v);
    if (!v || !(n > 0)) return;
    this.coins.tip(c.instructor.id, n, 'Thank you for ' + c.title).subscribe(r => this.toast.success(`Sent! ${r.balance} coins left`));
  }

  protected enroll() {
    const c = this.course()!;
    this.busy.set(true);
    this.learning.enroll(c.id).subscribe({
      next: () => { this.toast.success('You are enrolled!'); this.router.navigate(['/learn', c.id]); },
      error: () => this.busy.set(false),
    });
  }

  protected addToCart() {
    const c = this.course()!;
    this.busy.set(true);
    this.cart.add(c.id, c.title).subscribe({ next: () => this.busy.set(false), error: () => this.busy.set(false) });
  }

  protected buyNow() {
    const c = this.course()!;
    this.router.navigate(['/cart'], { queryParams: { buy: c.id } });
  }
}
