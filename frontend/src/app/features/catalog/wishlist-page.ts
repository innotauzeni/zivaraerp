import { ChangeDetectionStrategy, Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CartStore } from '../../core/cart.store';
import { Course } from '../../core/models';
import { WishlistStore } from '../../core/wishlist.store';
import { EngagementApi } from '../../data/engagement.api';
import { UI } from '../../shared/ui';

/** Courses the learner saved for later, with quick "add to cart". */
@Component({
  selector: 'app-wishlist-page',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Learning" title="Wishlist" [subtitle]="total() + ' saved course' + (total() === 1 ? '' : 's')">
        <a class="btn btn-outline" routerLink="/courses"><app-icon name="compass" [size]="16" /> Explore courses</a>
      </app-page-header>

      @if (loading() && !items().length) {
        <div class="grid">@for (i of [1,2,3,4]; track i) { <div class="skeleton" style="height:300px"></div> }</div>
      } @else {
        <div class="grid">
          @for (c of items(); track c.id) {
            <div class="cell">
              <app-course-card [course]="c" />
              @if (c.price > 0) {
                <button class="btn btn-outline btn-sm" type="button" (click)="addToCart(c)" [disabled]="cart.courseIds().has(c.id)">
                  <app-icon name="shopping-cart" [size]="15" /> {{ cart.courseIds().has(c.id) ? 'In cart' : 'Add to cart' }}</button>
              } @else {
                <a class="btn btn-outline btn-sm" [routerLink]="['/courses', c.id]"><app-icon name="play-circle" [size]="15" /> Enroll free</a>
              }
            </div>
          } @empty {
            <div class="card full"><app-empty icon="heart" title="Your wishlist is empty"
              text="Tap the heart on any course to save it for later.">
              <a class="btn btn-primary" routerLink="/courses">Browse courses</a></app-empty></div>
          }
        </div>
        <app-paginator class="flat" [page]="page()" [size]="size" [total]="total()" (pageChange)="load($event)" />
      }
    </div>
  `,
  styles: [`
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 18px; }
    .cell { display: flex; flex-direction: column; gap: 8px; }
    .full { grid-column: 1 / -1; }
  `],
})
export class WishlistPage {
  private api = inject(EngagementApi);
  private wishlist = inject(WishlistStore);
  protected cart = inject(CartStore);

  protected readonly items = signal<Course[]>([]);
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly size = 12;

  constructor() {
    // reload when a heart is toggled on this page (count changes)
    effect(() => { this.wishlist.count(); untracked(() => this.load(this.page())); });
  }

  protected load(page: number) {
    this.loading.set(true);
    this.api.wishlist(page, this.size).subscribe({
      next: p => {
        if (p.content.length === 0 && p.number > 0) { this.load(p.number - 1); return; }
        this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false);
      },
      error: () => this.loading.set(false),
    });
  }

  protected addToCart(c: Course) { this.cart.add(c.id, c.title).subscribe(); }
}
