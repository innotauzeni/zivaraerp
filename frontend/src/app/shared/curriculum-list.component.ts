import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { Curriculum, Lesson } from '../core/models';
import { IconComponent } from './icon.component';
import { DurationPipe } from './format';

/** Collapsible section/lesson outline, shared by the course page and the player sidebar. */
@Component({
  selector: 'app-curriculum-list',
  imports: [IconComponent, DurationPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (s of curriculum().sections; track s.id; let i = $index) {
      <div class="sec">
        <button class="sec-head" type="button" (click)="toggle(s.id)">
          <app-icon [name]="closed().has(s.id) ? 'chevron-right' : 'chevron-down'" [size]="16" />
          <span class="sec-title">{{ i + 1 }}. {{ s.title }}</span>
          <span class="faint small">{{ s.lessonCount }} · {{ s.durationSeconds | duration }}</span>
        </button>
        @if (!closed().has(s.id)) {
          @for (l of s.lessons; track l.id) {
            <button class="lesson" type="button" [class.active]="activeId() === l.id" [class.locked]="!l.unlocked"
                    [disabled]="!l.unlocked" (click)="select.emit(l)">
              @if (l.completed) { <app-icon class="done" name="circle-check" [size]="17" /> }
              @else { <app-icon [name]="l.unlocked ? (l.type === 'VIDEO' ? 'play-circle' : l.type === 'QUIZ' ? 'clipboard-check' : l.type === 'SCORM' ? 'package' : l.type === 'EMBED' ? 'globe' : l.type === 'INTERACTIVE' ? 'sparkles' : l.type === 'LTI' ? 'puzzle' : 'file-text') : 'lock'" [size]="17" /> }
              <span class="l-title">{{ l.title }}</span>
              @if (l.preview && !curriculum().enrolled) { <span class="badge info">Preview</span> }
              <span class="faint small">{{ l.durationSeconds | duration }}</span>
            </button>
          } @empty {
            <p class="faint small empty">No lessons yet</p>
          }
        }
      </div>
    }
  `,
  styles: [`
    .sec { border-bottom: 1px solid var(--border); }
    .sec:last-child { border-bottom: 0; }
    .sec-head { display: flex; align-items: center; gap: 10px; width: 100%; padding: 14px 16px; border: 0; background: var(--surface-2);
      color: var(--text); font: 600 .9rem var(--font); cursor: pointer; text-align: left; }
    .sec-title { flex: 1; }
    .lesson { display: flex; align-items: center; gap: 10px; width: 100%; padding: 11px 16px 11px 22px; border: 0; background: transparent;
      color: var(--text); font: 400 .88rem var(--font); cursor: pointer; text-align: left; transition: background .12s; }
    .lesson:hover:not(:disabled) { background: var(--surface-2); }
    .lesson.active { background: var(--primary-soft); color: var(--primary); font-weight: 600; }
    .lesson.locked { color: var(--text-faint); cursor: default; }
    .l-title { flex: 1; }
    .done { color: var(--success); }
    .empty { padding: 10px 22px; }
  `],
})
export class CurriculumListComponent {
  readonly curriculum = input.required<Curriculum>();
  readonly activeId = input<number | null>(null);
  readonly select = output<Lesson>();
  protected readonly closed = signal<Set<number>>(new Set());

  protected toggle(id: number) {
    this.closed.update(s => {
      const n = new Set(s);
      n.has(id) ? n.delete(id) : n.add(id);
      return n;
    });
  }
}
