import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { BrandingService, mix } from '../core/branding.service';

let uid = 0;

/**
 * Site logo. White-label: shows the uploaded logo when there is one; otherwise the built-in mark
 * (a "Z"-shaped open book with a spark) drawn in the client's brand colours, next to the site name.
 */
@Component({
  selector: 'app-logo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (logoUrl(); as url) {
      <img class="img" [src]="url" [alt]="name() + ' logo'" [style.height.px]="size()" />
    } @else {
      <svg class="mark" [attr.width]="size()" [attr.height]="size()" viewBox="0 0 64 64" role="img" [attr.aria-label]="name() + ' logo'">
        <defs>
          <linearGradient [attr.id]="gid" x1="0" y1="0" x2="64" y2="64" gradientUnits="userSpaceOnUse">
            <stop offset="0" [attr.stop-color]="primary()" />
            <stop offset=".55" [attr.stop-color]="middle()" />
            <stop offset="1" [attr.stop-color]="accent()" />
          </linearGradient>
          <linearGradient [attr.id]="gid + 's'" x1="0" y1="0" x2="0" y2="64" gradientUnits="userSpaceOnUse">
            <stop offset="0" stop-color="#fff" stop-opacity=".22" />
            <stop offset=".5" stop-color="#fff" stop-opacity="0" />
          </linearGradient>
        </defs>
        <rect width="64" height="64" rx="16" [attr.fill]="'url(#' + gid + ')'" />
        <rect width="64" height="64" rx="16" [attr.fill]="'url(#' + gid + 's)'" />
        <path d="M17 21.5 Q28.5 17 40.5 20.5 L22.5 43.5 Q34 47.5 47 43" fill="none" stroke="#fff" stroke-width="5.5"
              stroke-linecap="round" stroke-linejoin="round" />
        <path d="M47.5 9.5 L49.2 14.8 L54.5 16.5 L49.2 18.2 L47.5 23.5 L45.8 18.2 L40.5 16.5 L45.8 14.8 Z" fill="#fcd34d" />
      </svg>
    }
    @if (wordmark()) {
      <span class="word" [class.light]="tone() === 'light'" [style.font-size.px]="size() * 0.62"
            [style.--w1]="wordStart()" [style.--w2]="wordEnd()">{{ name() }}</span>
    }
  `,
  styles: [`
    :host { display: inline-flex; align-items: center; gap: 10px; line-height: 1; min-width: 0; }
    .mark { flex: none; filter: drop-shadow(0 4px 10px rgba(0, 0, 0, .18)); }
    .img { flex: none; width: auto; max-width: 180px; object-fit: contain; border-radius: 8px; }
    .word { font-weight: 800; letter-spacing: -.03em; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
      background: linear-gradient(90deg, var(--w1), var(--w2)); -webkit-background-clip: text; background-clip: text; -webkit-text-fill-color: transparent; }
    :host-context([data-theme="dark"]) .word:not(.light) { background: linear-gradient(90deg, #e2e8f0, #cbd5e1); -webkit-background-clip: text; background-clip: text; }
    @media (prefers-color-scheme: dark) {
      :host-context(html:not([data-theme="light"])) .word:not(.light) { background: linear-gradient(90deg, #e2e8f0, #cbd5e1); -webkit-background-clip: text; background-clip: text; }
    }
    .word.light { background: none; -webkit-text-fill-color: #fff; color: #fff; }
  `],
})
export class LogoComponent {
  private branding = inject(BrandingService);
  readonly size = input(34);
  readonly wordmark = input(true);
  readonly tone = input<'default' | 'light'>('default');
  protected readonly name = this.branding.name;
  protected readonly logoUrl = this.branding.logoUrl;
  protected readonly primary = this.branding.primary;
  protected readonly accent = this.branding.accent;
  protected readonly middle = computed(() => mix(this.primary(), this.accent(), 0.5));
  protected readonly wordStart = computed(() => mix(this.primary(), '#000000', 0.12));
  protected readonly wordEnd = computed(() => mix(this.accent(), '#000000', 0.15));
  protected readonly gid = 'zv-grad-' + ++uid;
}
