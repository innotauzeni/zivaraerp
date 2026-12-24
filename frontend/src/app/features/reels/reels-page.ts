import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, ElementRef, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Reel } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { ContentApi } from '../../data/content.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

/**
 * TikTok-style feed: one full-height vertical video per screen, snap scrolling, autoplay of the reel in view,
 * tap to pause, double-tap to like, infinite loading.
 */
@Component({
  selector: 'app-reels-page',
  imports: [RouterLink, AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="feed" #feed>
      @for (r of reels(); track r.id; let i = $index) {
        <section class="reel" [attr.data-index]="i">
          <video [src]="r.videoUrl" loop playsinline preload="metadata" [muted]="muted()"
                 (click)="togglePlay($event)" (dblclick)="like(r, true)"></video>
          @if (burst() === r.id) { <div class="burst"><app-icon name="heart" [size]="96" /></div> }
          <div class="shade"></div>

          <div class="meta">
            <a class="author" [routerLink]="['/instructors', r.author.id]">
              <app-avatar [name]="r.author.fullName" [src]="r.author.avatarUrl" [size]="38" /><strong>{{ r.author.fullName }}</strong></a>
            @if (r.caption) { <p class="caption">{{ r.caption }}</p> }
            @if (r.course; as c) {
              <a class="course" [routerLink]="['/courses', c.id]"><app-icon name="graduation-cap" [size]="16" /> {{ c.title }} <app-icon name="chevron-right" [size]="14" /></a>
            }
          </div>

          <div class="actions">
            <button class="act" [class.liked]="r.likedByMe" (click)="like(r)" aria-label="Like">
              <app-icon name="heart" [size]="28" /><span>{{ compact(r.likes) }}</span></button>
            <div class="act static"><app-icon name="eye" [size]="26" /><span>{{ compact(r.views) }}</span></div>
            <button class="act" (click)="share(r)" aria-label="Share"><app-icon name="share-2" [size]="26" /><span>Share</span></button>
            <button class="act" (click)="muted.set(!muted())" aria-label="Sound"><app-icon [name]="muted() ? 'volume-x' : 'volume-2'" [size]="26" /></button>
          </div>
        </section>
      } @empty {
        @if (loaded()) {
          <section class="reel empty">
            <app-empty icon="clapperboard" title="No reels yet" text="Instructors haven't posted short videos yet. Check back soon!" />
          </section>
        } @else { <section class="reel empty"><app-spinner [size]="36" /></section> }
      }
    </div>
  `,
  styles: [`
    :host { display: block; margin: -28px -32px -48px; }
    .feed { height: calc(100vh - var(--topbar-h)); overflow-y: auto; scroll-snap-type: y mandatory; background: #000; scrollbar-width: none; }
    .feed::-webkit-scrollbar { display: none; }
    .reel { position: relative; height: 100%; scroll-snap-align: start; scroll-snap-stop: always; display: grid; place-items: center; overflow: hidden; }
    .reel.empty { background: var(--bg); }
    video { height: 100%; width: 100%; max-width: calc((100vh - var(--topbar-h)) * 9 / 16); object-fit: cover; background: #111; cursor: pointer; }
    .shade { position: absolute; inset: auto 0 0 0; height: 45%; background: linear-gradient(transparent, rgba(0,0,0,.75)); pointer-events: none; }
    .meta { position: absolute; left: 50%; transform: translateX(-50%); bottom: 24px; width: min(calc((100vh - var(--topbar-h)) * 9 / 16), 100%);
      padding: 0 84px 0 18px; color: #fff; display: flex; flex-direction: column; gap: 10px; }
    .author { display: flex; align-items: center; gap: 10px; color: #fff; }
    .caption { font-size: .95rem; line-height: 1.45; text-shadow: 0 1px 3px rgba(0,0,0,.6); white-space: pre-line; }
    .course { display: inline-flex; align-items: center; gap: 6px; width: fit-content; padding: 8px 12px; border-radius: 999px;
      background: rgba(255,255,255,.18); backdrop-filter: blur(8px); color: #fff; font-weight: 600; font-size: .85rem; }
    .actions { position: absolute; bottom: 30px; right: calc(50% - min(calc((100vh - var(--topbar-h)) * 9 / 32), 50%) + 12px);
      display: flex; flex-direction: column; gap: 18px; }
    .act { display: flex; flex-direction: column; align-items: center; gap: 4px; border: 0; background: none; color: #fff; cursor: pointer;
      font: 600 .75rem var(--font); filter: drop-shadow(0 1px 3px rgba(0,0,0,.6)); }
    .act.static { cursor: default; }
    .act.liked { color: #ff3b5c; }
    .burst { position: absolute; color: #ff3b5c; animation: pop .7s ease forwards; pointer-events: none; filter: drop-shadow(0 4px 12px rgba(0,0,0,.4)); }
    @keyframes pop { 0% { transform: scale(.4); opacity: 0; } 30% { transform: scale(1.1); opacity: 1; } 100% { transform: scale(1); opacity: 0; } }
    @media (max-width: 980px) { :host { margin: -20px -16px -40px; } }
  `],
})
export class ReelsPage implements AfterViewInit {
  private api = inject(ContentApi);
  private auth = inject(AuthService);
  private router = inject(Router);
  private toast = inject(ToastService);
  private readonly feed = viewChild.required<ElementRef<HTMLElement>>('feed');

  protected readonly reels = signal<Reel[]>([]);
  protected readonly loaded = signal(false);
  protected readonly muted = signal(true);
  protected readonly burst = signal<number | null>(null);
  private page = 0;
  private last = false;
  private loading = false;
  private viewed = new Set<number>();
  private observer?: IntersectionObserver;
  private mutation?: MutationObserver;

  constructor() {
    this.load();
    inject(DestroyRef).onDestroy(() => { this.observer?.disconnect(); this.mutation?.disconnect(); });
  }

  ngAfterViewInit() {
    const root = this.feed().nativeElement;
    // play the reel that is (mostly) on screen, pause the rest; load more near the end
    this.observer = new IntersectionObserver(entries => {
      for (const e of entries) {
        const video = e.target.querySelector('video');
        const index = Number((e.target as HTMLElement).dataset['index']);
        if (!video) continue;
        if (e.isIntersecting) {
          video.play().catch(() => {});
          this.countView(index);
          if (index >= this.reels().length - 2) this.load();
        } else {
          video.pause();
        }
      }
    }, { root, threshold: 0.7 });
    this.mutation = new MutationObserver(() => root.querySelectorAll('.reel[data-index]').forEach(el => this.observer!.observe(el)));
    this.mutation.observe(root, { childList: true });
  }

  protected togglePlay(e: Event) {
    const v = e.target as HTMLVideoElement;
    v.paused ? v.play().catch(() => {}) : v.pause();
  }

  protected like(r: Reel, fromDoubleTap = false) {
    if (!this.auth.isLoggedIn()) { this.router.navigate(['/login'], { queryParams: { returnUrl: '/reels' } }); return; }
    if (fromDoubleTap) {
      this.burst.set(r.id);
      setTimeout(() => this.burst.set(null), 700);
      if (r.likedByMe) return;
    }
    this.api.likeReel(r.id).subscribe(res =>
      this.reels.update(list => list.map(x => (x.id === r.id ? { ...x, likedByMe: res.liked, likes: res.likes } : x))));
  }

  protected share(r: Reel) {
    const url = r.course ? `${location.origin}/courses/${r.course.id}` : `${location.origin}/reels`;
    if (navigator.share) navigator.share({ title: r.caption ?? 'Learning reel', url }).catch(() => {});
    else navigator.clipboard?.writeText(url).then(() => this.toast.success('Link copied'));
  }

  protected compact(n: number) {
    return new Intl.NumberFormat('en', { notation: 'compact', maximumFractionDigits: 1 }).format(n);
  }

  private countView(index: number) {
    const r = this.reels()[index];
    if (r && !this.viewed.has(r.id)) {
      this.viewed.add(r.id);
      this.api.viewReel(r.id).subscribe({ error: () => {} });
    }
  }

  private load() {
    if (this.loading || this.last) return;
    this.loading = true;
    this.api.reels(this.page).subscribe({
      next: p => {
        this.reels.update(l => [...l, ...p.content]);
        this.last = p.number + 1 >= p.totalPages;
        this.page++;
        this.loading = false;
        this.loaded.set(true);
      },
      error: () => { this.loading = false; this.loaded.set(true); },
    });
  }
}
