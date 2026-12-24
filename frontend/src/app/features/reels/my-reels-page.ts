import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Course, Reel } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { ContentApi } from '../../data/content.api';
import { UI } from '../../shared/ui';

/** Instructor: post short vertical videos (max 3 min, 100MB) and see their views and likes. */
@Component({
  selector: 'app-my-reels-page',
  imports: [FormsModule, RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Teaching" title="My reels" subtitle="Short vertical videos (up to 3 minutes) that teach one idea and lead to your course.">
        <a class="btn btn-outline" routerLink="/reels"><app-icon name="clapperboard" /> Open feed</a>
      </app-page-header>

      <div class="split">
        <div class="grid reels">
          @for (r of reels(); track r.id) {
            <article class="tile">
              <video [src]="r.videoUrl" muted playsinline preload="metadata" (mouseenter)="$any($event.target).play()" (mouseleave)="$any($event.target).pause()"></video>
              <div class="tile-meta">
                <p class="small truncate">{{ r.caption || 'No caption' }}</p>
                <div class="row small"><app-icon name="eye" [size]="14" /> {{ r.views }} <app-icon name="heart" [size]="14" /> {{ r.likes }}
                  <span class="spacer"></span>
                  <button class="btn btn-ghost btn-icon btn-sm del" (click)="remove(r)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button></div>
              </div>
            </article>
          } @empty {
            <div class="card" style="grid-column:1/-1"><app-empty icon="clapperboard" title="No reels yet" text="Post your first reel — quick tips do great." /></div>
          }
        </div>

        <form class="card stack" (ngSubmit)="post()">
          <h3>New reel</h3>
          <label class="drop" [class.has]="file()">
            @if (preview(); as p) { <video [src]="p" muted autoplay loop playsinline></video> }
            @else { <app-icon name="upload" [size]="28" /><strong>Choose a vertical video</strong><span class="faint small">MP4/WebM/MOV · up to 3 min · 100MB</span> }
            <input type="file" accept="video/mp4,video/webm,video/quicktime" hidden (change)="pick($event)" />
          </label>
          <div class="field"><label for="cap">Caption</label>
            <textarea id="cap" class="textarea" name="cap" [(ngModel)]="caption" maxlength="500" rows="3" placeholder="Java tip: records give you equals/hashCode for free"></textarea></div>
          <div class="field"><label for="crs">Link a course (optional)</label>
            <select id="crs" class="select" name="crs" [(ngModel)]="courseId">
              <option [ngValue]="null">No course</option>
              @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
            </select></div>
          <button class="btn btn-primary" type="submit" [disabled]="!file() || busy()">{{ busy() ? 'Uploading…' : 'Post reel' }}</button>
        </form>
      </div>
    </div>
  `,
  styles: [`
    .reels { grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); }
    .tile { position: relative; aspect-ratio: 9 / 16; border-radius: var(--radius); overflow: hidden; background: #000; }
    .tile video { width: 100%; height: 100%; object-fit: cover; }
    .tile-meta { position: absolute; inset: auto 0 0 0; padding: 10px; color: #fff; background: linear-gradient(transparent, rgba(0,0,0,.8)); display: flex; flex-direction: column; gap: 4px; }
    .del { color: #fff; }
    .drop { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 8px; aspect-ratio: 9 / 12; border: 2px dashed var(--border);
      border-radius: var(--radius); cursor: pointer; overflow: hidden; text-align: center; }
    .drop:hover { border-color: var(--primary); }
    .drop.has { border-style: solid; padding: 0; background: #000; }
    .drop video { width: 100%; height: 100%; object-fit: cover; }
  `],
})
export class MyReelsPage {
  private api = inject(ContentApi);
  private toast = inject(ToastService);
  protected readonly reels = signal<Reel[]>([]);
  protected readonly courses = signal<Course[]>([]);
  protected readonly file = signal<File | null>(null);
  protected readonly preview = signal<string | null>(null);
  protected readonly busy = signal(false);
  private duration: number | null = null;
  protected caption = '';
  protected courseId: number | null = null;

  constructor() {
    this.load();
    inject(CatalogApi).mine(0, 100).subscribe(p => this.courses.set(p.content));
  }

  protected pick(e: Event) {
    const f = (e.target as HTMLInputElement).files?.[0] ?? null;
    if (this.preview()) URL.revokeObjectURL(this.preview()!);
    this.file.set(f);
    this.preview.set(f ? URL.createObjectURL(f) : null);
    this.duration = null;
    if (f) {
      const v = document.createElement('video');
      v.preload = 'metadata';
      v.onloadedmetadata = () => {
        this.duration = Math.round(v.duration);
        if (this.duration > 180) this.toast.error('Reels can be at most 3 minutes');
      };
      v.src = this.preview()!;
    }
  }

  protected post() {
    this.busy.set(true);
    this.api.postReel(this.file()!, this.caption.trim() || null, this.courseId, this.duration).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success('Reel posted');
        this.file.set(null);
        this.preview.set(null);
        this.caption = '';
        this.load();
      },
      error: () => this.busy.set(false),
    });
  }

  protected remove(r: Reel) {
    if (!confirm('Delete this reel?')) return;
    this.api.deleteReel(r.id).subscribe(() => this.load());
  }

  private load() { this.api.myReels().subscribe(p => this.reels.set(p.content)); }
}
