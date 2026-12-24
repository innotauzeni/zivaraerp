import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, output, viewChild } from '@angular/core';
import { AuthService } from '../core/auth.service';
import { WishlistStore } from '../core/wishlist.store';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon.component';
import { FORMAT_PIPES, formatMoney, monthLabel } from './format';
import { Course } from '../core/models';
import { StarsComponent } from './stars.component';

/* Small presentational components used across every feature. */

@Component({
  selector: 'app-page-header',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="ph">
      <div class="ph-text">
        @if (eyebrow()) { <span class="eyebrow">{{ eyebrow() }}</span> }
        <h1>{{ title() }}</h1>
        @if (subtitle()) { <p class="muted">{{ subtitle() }}</p> }
      </div>
      <div class="row wrap"><ng-content /></div>
    </header>
  `,
  styles: [`
    .ph { display: flex; align-items: flex-end; gap: 16px; flex-wrap: wrap; }
    .ph-text { flex: 1; min-width: 240px; display: flex; flex-direction: column; gap: 4px; }
    .eyebrow { font-size: .75rem; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; color: var(--primary); }
  `],
})
export class PageHeaderComponent {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
  readonly eyebrow = input<string>();
}

@Component({
  selector: 'app-stat-card',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card stat">
      <div class="stat-icon" [style.--tone]="tone()"><app-icon [name]="icon()" [size]="20" /></div>
      <div class="stat-body">
        <span class="muted small">{{ label() }}</span>
        <strong class="stat-value">{{ value() }}</strong>
        @if (hint()) { <span class="faint small">{{ hint() }}</span> }
      </div>
    </div>
  `,
  styles: [`
    .stat { display: flex; gap: 14px; align-items: flex-start; transition: transform .2s var(--ease), box-shadow .2s; }
    .stat:hover { transform: translateY(-2px); box-shadow: var(--shadow); }
    .stat-icon { width: 44px; height: 44px; border-radius: 12px; display: grid; place-items: center; flex: none;
      color: var(--tone, var(--primary)); background: color-mix(in srgb, var(--tone, var(--primary)) 14%, transparent); }
    .stat-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
    .stat-value { font-size: 1.55rem; font-weight: 750; letter-spacing: -.02em; line-height: 1.2; }
  `],
})
export class StatCardComponent {
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
  readonly icon = input('circle');
  readonly hint = input<string>();
  readonly tone = input('var(--primary)');
}

export interface BarPoint { label: string; value: number; value2?: number; }

/** Responsive SVG bar chart; optional second series drawn as a lighter overlay bar. */
@Component({
  selector: 'app-bar-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="chart">
      <svg [attr.viewBox]="'0 0 ' + W + ' ' + H" preserveAspectRatio="none" role="img" [attr.aria-label]="ariaLabel()">
        @for (g of grid(); track g.y) {
          <line [attr.x1]="0" [attr.x2]="W" [attr.y1]="g.y" [attr.y2]="g.y" class="grid" />
        }
        @for (b of bars(); track b.label) {
          <g>
            <title>{{ b.label }}: {{ b.text }}{{ b.text2 ? ' · ' + label2() + ' ' + b.text2 : '' }}</title>
            <rect [attr.x]="b.x" [attr.y]="b.y" [attr.width]="b.w" [attr.height]="b.h" rx="6" class="bar" />
            @if (b.h2 > 0) {
              <rect [attr.x]="b.x + b.w * .22" [attr.y]="b.y2" [attr.width]="b.w * .56" [attr.height]="b.h2" rx="4" class="bar2" />
            }
          </g>
        }
      </svg>
      <div class="labels">
        @for (b of bars(); track b.label) { <span>{{ b.label }}</span> }
      </div>
    </div>
  `,
  styles: [`
    .chart { display: flex; flex-direction: column; gap: 8px; }
    svg { width: 100%; height: 220px; display: block; }
    .grid { stroke: var(--border); stroke-dasharray: 3 4; }
    .bar { fill: var(--primary); opacity: .9; transition: opacity .15s; }
    .bar:hover { opacity: 1; }
    .bar2 { fill: var(--accent); opacity: .85; pointer-events: none; }
    .labels { display: flex; justify-content: space-around; font-size: .72rem; color: var(--text-faint); }
    .labels span { flex: 1; text-align: center; }
  `],
})
export class BarChartComponent {
  readonly data = input.required<BarPoint[]>();
  readonly money = input(true);
  readonly label2 = input('');
  readonly ariaLabel = input('Chart');
  protected readonly W = 600;
  protected readonly H = 220;

  private readonly max = computed(() => Math.max(1, ...this.data().map(d => Math.max(d.value, d.value2 ?? 0))));
  protected readonly grid = computed(() => [0.25, 0.5, 0.75, 1].map(f => ({ y: this.H - f * (this.H - 10) })));
  protected readonly bars = computed(() => {
    const n = Math.max(1, this.data().length);
    const slot = this.W / n;
    const w = Math.min(46, slot * 0.6);
    const fmt = (v: number) => (this.money() ? formatMoney(v) : String(v));
    return this.data().map((d, i) => {
      const h = (Math.max(0, d.value) / this.max()) * (this.H - 10);
      const h2 = (Math.max(0, d.value2 ?? 0) / this.max()) * (this.H - 10);
      return {
        label: d.label, text: fmt(d.value), text2: d.value2 !== undefined ? fmt(d.value2) : '',
        x: i * slot + (slot - w) / 2, w, y: this.H - h, h: Math.max(h, d.value > 0 ? 2 : 0),
        y2: this.H - h2, h2,
      };
    });
  });

  static monthly(points: { month: string; gross?: number; net?: number; platformFee?: number }[],
                 primary: 'gross' | 'net', secondary?: 'platformFee' | 'net'): BarPoint[] {
    return points.map(p => ({
      label: monthLabel(p.month),
      value: Number(p[primary] ?? 0),
      value2: secondary ? Number(p[secondary] ?? 0) : undefined,
    }));
  }
}

@Component({
  selector: 'app-progress',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="row" style="gap:10px">
      <div class="progress" style="flex:1"><span [style.width.%]="value()"></span></div>
      @if (showLabel()) { <span class="small strong" style="min-width:38px;text-align:right">{{ value() }}%</span> }
    </div>
  `,
})
export class ProgressComponent {
  readonly value = input(0);
  readonly showLabel = input(true);
}

@Component({
  selector: 'app-empty',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="empty">
      <div class="empty-icon"><app-icon [name]="icon()" [size]="26" /></div>
      <h3>{{ title() }}</h3>
      @if (text()) { <p class="muted">{{ text() }}</p> }
      <ng-content />
    </div>
  `,
  styles: [`
    .empty { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 10px; padding: 48px 20px; }
    .empty-icon { width: 60px; height: 60px; border-radius: 18px; display: grid; place-items: center;
      background: var(--primary-soft); color: var(--primary); margin-bottom: 4px; }
    p { max-width: 380px; }
  `],
})
export class EmptyStateComponent {
  readonly title = input.required<string>();
  readonly text = input<string>();
  readonly icon = input('inbox');
}

@Component({
  selector: 'app-spinner',
  template: `<span class="spinner" [style.width.px]="size()" [style.height.px]="size()"></span>`,
  styles: [`
    :host { display: inline-flex; }
    .spinner { border-radius: 50%; border: 2.5px solid var(--surface-3); border-top-color: var(--primary); animation: spin .7s linear infinite; }
  `],
})
export class SpinnerComponent {
  readonly size = input(22);
}

/** Native <dialog> modal: open() / close(); content projected. */
@Component({
  selector: 'app-modal',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog #dlg (close)="closed.emit()" (click)="backdrop($event)" [style.max-width.px]="width()">
      <div class="m-head">
        <h2>{{ title() }}</h2>
        <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="close()" aria-label="Close"><app-icon name="x" /></button>
      </div>
      <div class="m-body"><ng-content /></div>
    </dialog>
  `,
  styles: [`
    dialog { width: calc(100% - 32px); border: 1px solid var(--border); border-radius: var(--radius-lg); padding: 0;
      background: var(--surface); color: var(--text); box-shadow: var(--shadow-lg); }
    dialog[open] { animation: fade-up .25s var(--ease); }
    dialog::backdrop { background: rgba(8, 10, 20, .5); backdrop-filter: blur(3px); }
    .m-head { display: flex; align-items: center; padding: 18px 20px 0; }
    .m-head h2 { flex: 1; }
    .m-body { padding: 18px 20px 20px; max-height: 75vh; overflow: auto; }
  `],
})
export class ModalComponent {
  readonly title = input.required<string>();
  readonly width = input(560);
  readonly open = input(false);
  readonly closed = output<void>();
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  constructor() {
    effect(() => {
      const d = this.dlg().nativeElement;
      if (this.open() && !d.open) d.showModal();
      if (!this.open() && d.open) d.close();
    });
  }

  close() { this.dlg().nativeElement.close(); }

  protected backdrop(e: MouseEvent) {
    if (e.target === this.dlg().nativeElement) this.close();
  }
}

@Component({
  selector: 'app-course-card',
  imports: [RouterLink, IconComponent, StarsComponent, ...FORMAT_PIPES],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="cc" [routerLink]="link() ?? ['/courses', course().id]">
      <div class="thumb">
        @if (course().thumbnailUrl) { <img [src]="course().thumbnailUrl" [alt]="course().title" loading="lazy" /> }
        @else { <div class="thumb-ph"><app-icon name="graduation-cap" [size]="34" /></div> }
        @if (showStatus()) { <span class="badge status" [class]="'badge status ' + (course().status | tone)">{{ course().status }}</span> }
        @if (canSave()) {
          <button class="heart" type="button" [class.on]="wishlist.has(course().id)" (click)="save($event)"
                  [attr.aria-label]="wishlist.has(course().id) ? 'Remove from wishlist' : 'Save to wishlist'" [attr.aria-pressed]="wishlist.has(course().id)">
            <app-icon name="heart" [size]="17" /></button>
        }
      </div>
      <div class="cc-body">
        <span class="badge primary">{{ course().category.name }}</span>
        <h3 class="cc-title">{{ course().title }}</h3>
        <span class="muted small">{{ course().instructor.fullName }}</span>
        @if (course().rating) {
          <span class="rate"><strong>{{ course().rating }}</strong><app-stars [value]="course().rating" [size]="13" /><span class="faint small">({{ course().ratingCount }})</span></span>
        }
        @if (course().students) { <span class="faint small"><app-icon name="users" [size]="13" /> {{ course().students }} student{{ course().students === 1 ? '' : 's' }}</span> }
        <div class="row cc-foot">
          <span class="faint small">{{ course().level | level }}</span>
          <span class="spacer"></span>
          <strong>{{ course().price > 0 ? (course().price | money) : 'Free' }}</strong>
        </div>
      </div>
    </a>
  `,
  styles: [`
    .cc { display: flex; flex-direction: column; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius);
      overflow: hidden; color: inherit; transition: transform .2s var(--ease), box-shadow .2s; height: 100%; }
    .cc:hover { text-decoration: none; transform: translateY(-3px); box-shadow: var(--shadow); }
    .thumb { position: relative; aspect-ratio: 16 / 9; background: var(--surface-2); }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .thumb-ph { width: 100%; height: 100%; display: grid; place-items: center; color: #fff; background: var(--hero); opacity: .9; }
    .status { position: absolute; top: 10px; left: 10px; }
    .heart { position: absolute; top: 10px; right: 10px; width: 34px; height: 34px; border-radius: 50%; border: 0; cursor: pointer;
      display: grid; place-items: center; background: rgba(255,255,255,.92); color: #475569; box-shadow: var(--shadow-sm, 0 1px 3px rgba(0,0,0,.2));
      transition: transform .15s var(--ease), color .15s; }
    .heart:hover { transform: scale(1.08); color: #e11d48; }
    .heart.on { color: #e11d48; }
    .heart.on ::ng-deep svg { fill: currentColor; }
    .cc-body { padding: 14px 16px 16px; display: flex; flex-direction: column; gap: 6px; flex: 1; align-items: flex-start; }
    .cc-title { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
    .cc-foot { width: 100%; margin-top: auto; padding-top: 6px; }
    .rate { display: inline-flex; align-items: center; gap: 5px; font-size: .85rem; }
    .rate strong { color: #b9770e; }
  `],
})
export class CourseCardComponent {
  readonly course = input.required<Course>();
  readonly link = input<unknown[] | null>(null);
  readonly showStatus = input(false);
  /** Show the wishlist heart (default: for signed-in learners). */
  readonly saveable = input(true);
  protected readonly wishlist = inject(WishlistStore);
  private readonly auth = inject(AuthService);
  protected readonly canSave = computed(() => this.saveable() && !this.showStatus() && this.auth.isLoggedIn() && this.auth.can('learning.view'));

  protected save(e: Event) {
    e.preventDefault();
    e.stopPropagation();
    this.wishlist.toggle(this.course().id, this.course().title);
  }
}

/** Slice of a list for client-side paging (same shape as a server page). */
export function clientPage<T>(items: readonly T[], page: number, size: number) {
  const totalPages = Math.max(1, Math.ceil(items.length / size));
  const number = Math.min(Math.max(page, 0), totalPages - 1);
  return { content: items.slice(number * size, number * size + size), totalElements: items.length, totalPages, number, size };
}

/**
 * Pager for server or client pages: "Showing 21–40 of 180", numbered pages with gaps, previous/next and page size.
 * Hidden entirely when there is nothing to page.
 */
@Component({
  selector: 'app-paginator',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (total() > 0 && (pages() > 1 || sizes().length)) {
      <nav class="pager" aria-label="Pagination">
        <span class="muted small info">Showing <strong>{{ from() }}–{{ to() }}</strong> of <strong>{{ total() }}</strong></span>
        <span class="spacer"></span>
        @if (sizes().length) {
          <label class="small muted per">Per page
            <select class="select select-sm" [value]="size()" (change)="sizeChange.emit(+$any($event.target).value)">
              @for (s of sizes(); track s) { <option [value]="s" [selected]="s === size()">{{ s }}</option> }
            </select>
          </label>
        }
        @if (pages() > 1) {
          <div class="nums">
            <button class="btn btn-ghost btn-icon btn-sm" type="button" [disabled]="page() === 0" (click)="go(page() - 1)" aria-label="Previous page">
              <app-icon name="chevron-left" [size]="16" /></button>
            @for (n of numbers(); track $index) {
              @if (n === -1) { <span class="gap">…</span> }
              @else {
                <button class="btn btn-sm num" type="button" [class.btn-primary]="n === page()" [class.btn-ghost]="n !== page()"
                        [attr.aria-current]="n === page() ? 'page' : null" (click)="go(n)">{{ n + 1 }}</button>
              }
            }
            <button class="btn btn-ghost btn-icon btn-sm" type="button" [disabled]="page() + 1 >= pages()" (click)="go(page() + 1)" aria-label="Next page">
              <app-icon name="chevron-right" [size]="16" /></button>
          </div>
        }
      </nav>
    }
  `,
  styles: [`
    .pager { display: flex; align-items: center; flex-wrap: wrap; gap: 10px 16px; padding: 12px 16px; border-top: 1px solid var(--border); }
    :host(.flat) .pager { border-top: 0; padding: 14px 0 0; }
    .nums { display: flex; align-items: center; gap: 4px; }
    .num { min-width: 34px; justify-content: center; }
    .gap { padding: 0 4px; color: var(--text-faint); }
    .per { display: inline-flex; align-items: center; gap: 8px; }
    .select-sm { width: auto; padding: 4px 28px 4px 10px; height: 32px; }
    @media (max-width: 600px) { .info { width: 100%; } .spacer { display: none; } }
  `],
})
export class PaginatorComponent {
  /** 0-based page index. */
  readonly page = input(0);
  readonly size = input(20);
  readonly total = input(0);
  /** Page-size choices; empty hides the selector. */
  readonly sizes = input<number[]>([]);
  readonly pageChange = output<number>();
  readonly sizeChange = output<number>();

  protected readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / Math.max(1, this.size()))));
  protected readonly from = computed(() => (this.total() === 0 ? 0 : this.page() * this.size() + 1));
  protected readonly to = computed(() => Math.min(this.total(), (this.page() + 1) * this.size()));
  /** Page indexes to show; -1 marks a gap. Always first, last and two either side of the current page. */
  protected readonly numbers = computed(() => {
    const last = this.pages() - 1, cur = this.page(), out: number[] = [];
    for (let i = 0; i <= last; i++) {
      if (i === 0 || i === last || Math.abs(i - cur) <= 1 || (cur <= 2 && i <= 3) || (cur >= last - 2 && i >= last - 3)) out.push(i);
      else if (out[out.length - 1] !== -1) out.push(-1);
    }
    return out;
  });

  protected go(n: number) {
    if (n >= 0 && n < this.pages() && n !== this.page()) this.pageChange.emit(n);
  }
}

export const UI = [
  PageHeaderComponent, StatCardComponent, BarChartComponent, ProgressComponent, EmptyStateComponent,
  SpinnerComponent, ModalComponent, CourseCardComponent, PaginatorComponent, IconComponent, StarsComponent, ...FORMAT_PIPES,
] as const;
