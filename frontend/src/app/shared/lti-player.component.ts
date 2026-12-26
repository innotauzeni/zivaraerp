import { ChangeDetectionStrategy, Component, input, inject, signal } from '@angular/core';
import { LtiApi, postForm } from '../data/lti.api';
import { IconComponent } from './icon.component';

/** Opens an external LTI 1.3 tool for a lesson, inside the page or in a new tab. */
@Component({
  selector: 'app-lti-player',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="lti">
      @if (error()) {
        <p class="err"><app-icon name="circle-alert" [size]="16" /> {{ error() }}</p>
      }
      @if (!started()) {
        <div class="start">
          <app-icon name="puzzle" [size]="34" />
          <p class="muted">This lesson opens an outside learning tool. You are signed in to it automatically.</p>
          <div class="btns">
            <button class="btn btn-primary" type="button" (click)="open(false)"><app-icon name="play" /> Open here</button>
            <button class="btn btn-outline" type="button" (click)="open(true)"><app-icon name="external-link" /> Open in a new tab</button>
          </div>
        </div>
      }
      <iframe [name]="frame" [hidden]="!inFrame()" title="Learning tool" allow="fullscreen; microphone; camera; clipboard-write"></iframe>
    </div>
  `,
  styles: [`
    .lti { display: grid; gap: 10px; }
    .start { display: grid; justify-items: center; gap: 10px; padding: 40px 16px; text-align: center; border: 1px dashed var(--border); border-radius: 12px; }
    .btns { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
    iframe { width: 100%; height: 75vh; border: 1px solid var(--border); border-radius: 12px; background: #fff; }
    .err { color: var(--danger, #b91c1c); display: flex; gap: 6px; align-items: center; }
  `],
})
export class LtiPlayerComponent {
  readonly lessonId = input.required<number>();
  private api = inject(LtiApi);
  protected readonly frame = 'lti-frame-' + Math.random().toString(36).slice(2);
  protected readonly started = signal(false);
  protected readonly inFrame = signal(false);
  protected readonly error = signal<string | null>(null);

  protected open(newTab: boolean) {
    this.error.set(null);
    this.api.launch(this.lessonId()).subscribe({
      next: f => {
        this.started.set(!newTab);
        this.inFrame.set(!newTab);
        postForm(f.action, f.fields, newTab ? '_blank' : this.frame);
      },
      error: e => this.error.set(e?.error?.message ?? 'The tool could not be opened.'),
    });
  }
}
