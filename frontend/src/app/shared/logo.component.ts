import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { environment } from '../../environments/environment';

let uid = 0;

/**
 * Zivara logo: a gradient tile with a "Z" drawn as an open book (two curved pages joined by the spine)
 * and a gold spark for insight. Wordmark optional; tone="light" for dark/hero backgrounds.
 */
@Component({
  selector: 'app-logo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg class="mark" [attr.width]="size()" [attr.height]="size()" viewBox="0 0 64 64" role="img" [attr.aria-label]="brand + ' logo'">
      <defs>
        <linearGradient [attr.id]="gid" x1="0" y1="0" x2="64" y2="64" gradientUnits="userSpaceOnUse">
          <stop offset="0" stop-color="#5b4cf0" />
          <stop offset=".55" stop-color="#8b5cf6" />
          <stop offset="1" stop-color="#0ea5e9" />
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
    @if (wordmark()) { <span class="word" [class.light]="tone() === 'light'" [style.font-size.px]="size() * 0.62">{{ brand }}</span> }
  `,
  styles: [`
    :host { display: inline-flex; align-items: center; gap: 10px; line-height: 1; }
    .mark { flex: none; filter: drop-shadow(0 4px 10px rgba(91, 76, 240, .28)); }
    .word { font-weight: 800; letter-spacing: -.03em; color: var(--text);
      background: linear-gradient(90deg, #4f3fe6, #7c3aed 60%, #0284c7); -webkit-background-clip: text; background-clip: text; -webkit-text-fill-color: transparent; }
    :host-context([data-theme="dark"]) .word:not(.light) {
      background: linear-gradient(90deg, #a5b4fc, #c4b5fd 60%, #7dd3fc); -webkit-background-clip: text; background-clip: text; }
    @media (prefers-color-scheme: dark) {
      :host-context(html:not([data-theme="light"])) .word:not(.light) {
        background: linear-gradient(90deg, #a5b4fc, #c4b5fd 60%, #7dd3fc); -webkit-background-clip: text; background-clip: text; }
    }
    .word.light { background: none; -webkit-text-fill-color: #fff; color: #fff; }
  `],
})
export class LogoComponent {
  readonly size = input(34);
  readonly wordmark = input(true);
  readonly tone = input<'default' | 'light'>('default');
  protected readonly brand = environment.brandName;
  protected readonly gid = 'zv-grad-' + ++uid;
}
