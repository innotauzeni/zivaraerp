import { ChangeDetectionStrategy, Component, computed, input, model, signal } from '@angular/core';

/** Star rating: read-only (value, supports halves) or editable (pass editable and bind [(value)]). */
@Component({
  selector: 'app-stars',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="stars" [class.editable]="editable()" [style.font-size.px]="size()" role="img"
          [attr.aria-label]="(value() ?? 0) + ' out of 5 stars'" (mouseleave)="hover.set(0)">
      @for (s of slots(); track $index) {
        <span class="star" (mouseenter)="editable() && hover.set($index + 1)" (click)="pick($index + 1)">
          <span class="bg">★</span><span class="fg" [style.width.%]="s">★</span>
        </span>
      }
    </span>
  `,
  styles: [`
    :host { display: inline-flex; }
    .stars { display: inline-flex; gap: 1px; line-height: 1; }
    .star { position: relative; display: inline-block; }
    .bg { color: var(--surface-3); }
    .fg { position: absolute; inset: 0 auto 0 0; overflow: hidden; color: #f5a524; white-space: nowrap; }
    .editable .star { cursor: pointer; transition: transform .1s; }
    .editable .star:hover { transform: scale(1.15); }
  `],
})
export class StarsComponent {
  readonly value = model<number | null>(0);
  readonly editable = input(false);
  readonly size = input(16);
  protected readonly hover = signal(0);
  protected readonly slots = computed(() => {
    const v = this.hover() || (this.value() ?? 0);
    return [1, 2, 3, 4, 5].map(i => Math.max(0, Math.min(1, v - i + 1)) * 100);
  });

  protected pick(n: number) {
    if (this.editable()) this.value.set(n);
  }
}
