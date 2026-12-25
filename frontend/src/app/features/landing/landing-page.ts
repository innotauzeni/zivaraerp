import { ChangeDetectionStrategy, Component, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { CartStore } from '../../core/cart.store';
import { Course, HomeData } from '../../core/models';
import { ThemeService } from '../../core/theme.service';
import { CatalogApi } from '../../data/catalog.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';
import { environment } from '../../../environments/environment';
import { LogoComponent } from '../../shared/logo.component';
import { BrandingService } from '../../core/branding.service';

/** Horizontally scrolling row of course cards with arrow buttons (Udemy-style shelf). */
@Component({
  selector: 'app-course-row',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="shelf">
      <div class="shelf-head">
        <div><h2>{{ title() }}</h2>@if (subtitle()) { <p class="muted">{{ subtitle() }}</p> }</div>
        <span class="spacer"></span>
        @if (link()) { <a class="small strong" [routerLink]="link()" [queryParams]="linkParams()">See all</a> }
        <button class="btn btn-outline btn-icon btn-sm nav" (click)="scroll(-1)" aria-label="Scroll left"><app-icon name="chevron-left" [size]="16" /></button>
        <button class="btn btn-outline btn-icon btn-sm nav" (click)="scroll(1)" aria-label="Scroll right"><app-icon name="chevron-right" [size]="16" /></button>
      </div>
      <div class="track" #track>
        @for (c of courses(); track c.id) { <div class="slot"><app-course-card [course]="c" /></div> }
      </div>
    </section>
  `,
  styles: [`
    .shelf { display: flex; flex-direction: column; gap: 14px; }
    .shelf-head { display: flex; align-items: flex-end; gap: 8px; }
    .shelf-head h2 { font-size: 1.35rem; font-weight: 750; }
    .track { display: grid; grid-auto-flow: column; grid-auto-columns: minmax(240px, 1fr); gap: 18px; overflow-x: auto;
      scroll-snap-type: x mandatory; scrollbar-width: none; padding: 4px 2px 10px; }
    .track::-webkit-scrollbar { display: none; }
    .slot { scroll-snap-align: start; min-width: 240px; }
    @media (min-width: 1200px) { .track { grid-auto-columns: calc((100% - 54px) / 4); } }
    @media (max-width: 600px) { .nav { display: none; } .track { grid-auto-columns: 78%; } }
  `],
})
export class CourseRowComponent {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
  readonly courses = input.required<Course[]>();
  readonly link = input<string | null>(null);
  readonly linkParams = input<Record<string, unknown> | null>(null);
  private readonly track = viewChild.required<ElementRef<HTMLElement>>('track');

  protected scroll(dir: number) {
    const el = this.track().nativeElement;
    el.scrollBy({ left: dir * el.clientWidth * 0.9, behavior: 'smooth' });
  }
}

/** Public home page. */
@Component({
  selector: 'app-landing-page',
  imports: [FormsModule, RouterLink, CourseRowComponent, AvatarComponent, LogoComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './landing-page.html',
  styleUrl: './landing-page.scss',
})
export class LandingPage {
  protected auth = inject(AuthService);
  protected theme = inject(ThemeService);
  protected cart = inject(CartStore);
  private router = inject(Router);

  protected readonly brand = inject(BrandingService).name;
  protected readonly b = inject(BrandingService).branding;
  protected readonly year = new Date().getFullYear();
  protected readonly home = signal<HomeData | null>(null);
  protected readonly menuOpen = signal(false);
  protected q = '';

  constructor() {
    inject(CatalogApi).home().subscribe(h => this.home.set(h));
    if (this.auth.isLoggedIn() && this.auth.can('learning.view')) this.cart.load().subscribe();
  }

  protected search() {
    this.router.navigate(['/courses'], { queryParams: this.q.trim() ? { q: this.q.trim() } : {} });
  }

  protected compact(n: number) {
    return new Intl.NumberFormat('en', { notation: 'compact', maximumFractionDigits: 1 }).format(n);
  }
}
