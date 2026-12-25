import { ChangeDetectionStrategy, Component, ElementRef, effect, inject, input, output, viewChild } from '@angular/core';
import { Lesson } from '../core/models';
import { RouterLink } from '@angular/router';
import { ContentApi } from '../data/content.api';
import { IconComponent } from './icon.component';

/** Plays a video lesson (resuming at the saved position) or shows an article; used by the player and previews. */
@Component({
  selector: 'app-lesson-viewer',
  imports: [IconComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (lesson().type === 'VIDEO') {
      @if (lesson().videoUrl) {
        <video #video class="video" [src]="lesson().videoUrl" controls playsinline
               (loadedmetadata)="resume()" (timeupdate)="tick()" (ended)="ended.emit()">
          @if (lesson().captionsUrl) { <track kind="subtitles" srclang="en" label="English" [src]="lesson().captionsUrl" default /> }
        </video>
      } @else {
        <div class="video placeholder"><app-icon name="video-off" [size]="40" /><span>Video coming soon</span></div>
      }
      @if (lesson().content) { <div class="article notes">{{ lesson().content }}</div> }
    } @else if (lesson().type === 'QUIZ') {
      <div class="quiz">
        <span class="quiz-icon"><app-icon name="clipboard-check" [size]="34" /></span>
        <h2>{{ lesson().title }}</h2>
        <p class="muted">{{ lesson().content || 'Check what you learned. Passing the quiz completes this lesson.' }}</p>
        @if (lesson().assessmentId) {
          <a class="btn btn-primary btn-lg" [routerLink]="['/assess', lesson().assessmentId]"><app-icon name="play" /> {{ lesson().completed ? 'Retake quiz' : 'Start quiz' }}</a>
        } @else { <span class="faint small">The instructor hasn't added questions yet.</span> }
      </div>
    } @else {
      <article class="article">{{ lesson().content || 'This lesson has no content yet.' }}</article>
    }
    @if (lesson().resources.length) {
      <div class="files">
        <span class="label">Downloads</span>
        @for (f of lesson().resources; track f.id) {
          <button class="file" type="button" (click)="download(f.id)">
            <app-icon name="file-down" [size]="18" /><span class="truncate">{{ f.title }}</span>
            <span class="faint small">{{ size(f.sizeBytes) }}</span>
          </button>
        }
      </div>
    }
  `,
  styles: [`
    .video { width: 100%; aspect-ratio: 16 / 9; border-radius: var(--radius); background: #000; display: block; }
    .placeholder { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 10px; color: #9aa0b8; background: var(--surface-3); }
    .article { white-space: pre-wrap; line-height: 1.75; font-size: 1rem; padding: 4px 2px; }
    .quiz { display: flex; flex-direction: column; align-items: center; gap: 12px; text-align: center; padding: 40px 20px;
      border-radius: var(--radius); background: var(--surface); border: 1px solid var(--border); }
    .quiz-icon { width: 72px; height: 72px; border-radius: 20px; display: grid; place-items: center; background: var(--info-soft); color: var(--accent); }
    .files { display: flex; flex-direction: column; gap: 8px; margin-top: 18px; }
    .file { display: flex; align-items: center; gap: 10px; padding: 10px 14px; border-radius: 10px; border: 1px solid var(--border);
      background: var(--surface); color: var(--text); font: inherit; cursor: pointer; text-align: left; }
    .file:hover { border-color: var(--primary); }
    .file app-icon { color: var(--primary); }
    .file .truncate { flex: 1; }
    .notes { margin-top: 18px; padding: 16px; border-radius: var(--radius); background: var(--surface-2); font-size: .93rem; }
  `],
})
export class LessonViewerComponent {
  readonly lesson = input.required<Lesson>();
  /** Emits the playback position about every 15 seconds. */
  readonly position = output<number>();
  readonly ended = output<void>();
  private readonly video = viewChild<ElementRef<HTMLVideoElement>>('video');
  private lastSent = 0;
  private content = inject(ContentApi);

  protected download(resourceId: number) {
    this.content.resourceLink(resourceId).subscribe(l => window.open(l.url, '_blank', 'noopener'));
  }

  protected size(bytes: number) {
    return bytes > 1048576 ? (bytes / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(bytes / 1024)) + ' KB';
  }

  constructor() {
    effect(() => { this.lesson(); this.lastSent = 0; });
  }

  protected resume() {
    const v = this.video()?.nativeElement;
    const at = this.lesson().positionSeconds ?? 0;
    if (v && at > 5 && at < v.duration - 5) v.currentTime = at;
  }

  protected tick() {
    const t = Math.floor(this.video()?.nativeElement.currentTime ?? 0);
    if (Math.abs(t - this.lastSent) >= 15) {
      this.lastSent = t;
      this.position.emit(t);
    }
  }
}
