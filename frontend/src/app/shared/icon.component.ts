import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ICONS } from './icons';

/**
 * Inline SVG icon from the Lucide set (ISC licence). The menu API stores icon names
 * (e.g. "book-open"), so icons are looked up by name; unknown names fall back to "circle".
 */
@Component({
  selector: 'app-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg xmlns="http://www.w3.org/2000/svg" [attr.width]="size()" [attr.height]="size()" viewBox="0 0 24 24"
         fill="none" stroke="currentColor" [attr.stroke-width]="stroke()" stroke-linecap="round" stroke-linejoin="round"
         aria-hidden="true">
      @for (n of nodes(); track $index) {
        @switch (n[0]) {
          @case ('path') { <path [attr.d]="n[1]['d']" /> }
          @case ('circle') { <circle [attr.cx]="n[1]['cx']" [attr.cy]="n[1]['cy']" [attr.r]="n[1]['r']" /> }
          @case ('rect') { <rect [attr.x]="n[1]['x']" [attr.y]="n[1]['y']" [attr.width]="n[1]['width']" [attr.height]="n[1]['height']" [attr.rx]="n[1]['rx']" [attr.ry]="n[1]['ry']" /> }
          @case ('line') { <line [attr.x1]="n[1]['x1']" [attr.y1]="n[1]['y1']" [attr.x2]="n[1]['x2']" [attr.y2]="n[1]['y2']" /> }
          @case ('polyline') { <polyline [attr.points]="n[1]['points']" /> }
          @case ('polygon') { <polygon [attr.points]="n[1]['points']" /> }
          @case ('ellipse') { <ellipse [attr.cx]="n[1]['cx']" [attr.cy]="n[1]['cy']" [attr.rx]="n[1]['rx']" [attr.ry]="n[1]['ry']" /> }
        }
      }
    </svg>
  `,
  styles: [`:host { display: inline-flex; flex: none; line-height: 0; }`],
})
export class IconComponent {
  readonly name = input.required<string>();
  readonly size = input(18);
  readonly stroke = input(2);
  protected readonly nodes = computed(() => ICONS[this.name()] ?? ICONS['circle']);
}
