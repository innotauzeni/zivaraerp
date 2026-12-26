import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DeepLinkCourse, LtiApi, postForm } from '../../data/lti.api';
import { classLabel } from '../../data/planning.api';
import { UI } from '../../shared/ui';

/** Course picker shown inside an LMS (LTI Deep Linking): the teacher ticks courses and they are added to the LMS course. */
@Component({
  selector: 'app-lti-deeplink-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <header>
        <h1>Add courses to your class</h1>
        <p class="muted">Tick the courses to add. Each becomes a link in your LMS; learners open it with their LMS account and their progress comes back as a grade.</p>
      </header>
      @if (error()) {
        <div class="card err"><app-icon name="circle-alert" /> {{ error() }}</div>
      } @else {
        <div class="bar">
          <input class="input" [(ngModel)]="q" placeholder="Search courses" aria-label="Search courses" />
          <span class="muted small">{{ picked().size }} selected</span>
          <button class="btn btn-primary" type="button" [disabled]="!picked().size || sending()" (click)="send()">
            <app-icon name="check" /> {{ sending() ? 'Adding…' : 'Add to LMS' }}
          </button>
        </div>
        <div class="grid">
          @for (c of filtered(); track c.id) {
            <button type="button" class="course card" [class.on]="picked().has(c.id)" (click)="toggle(c.id)">
              @if (c.thumbnailUrl) { <img [src]="c.thumbnailUrl" alt="" /> } @else { <div class="ph"><app-icon name="book-open" [size]="28" /></div> }
              <div class="info">
                <strong>{{ c.title }}</strong>
                @if (c.classLevel) { <span class="faint small">{{ label(c.classLevel) }}</span> }
              </div>
              <span class="tick"><app-icon [name]="picked().has(c.id) ? 'circle-check' : 'circle'" [size]="20" /></span>
            </button>
          } @empty { <p class="muted">No courses match.</p> }
        </div>
      }
    </div>
  `,
  styles: [`
    .wrap { max-width: 1000px; margin: 0 auto; padding: 24px; display: grid; gap: 16px; }
    h1 { margin: 0 0 4px; font-size: 1.4rem; }
    .bar { display: flex; gap: 12px; align-items: center; position: sticky; top: 0; background: var(--bg); padding: 8px 0; z-index: 1; }
    .bar .input { flex: 1; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 12px; }
    .course { position: relative; padding: 0; overflow: hidden; text-align: left; cursor: pointer; border: 2px solid transparent; display: grid; }
    .course.on { border-color: var(--primary); }
    .course img, .ph { width: 100%; aspect-ratio: 16/9; object-fit: cover; background: var(--surface-2, #eef); display: grid; place-items: center; }
    .info { padding: 10px 12px; display: grid; gap: 2px; }
    .tick { position: absolute; top: 8px; right: 8px; background: var(--surface, #fff); border-radius: 50%; color: var(--primary); display: grid; }
    .err { display: flex; gap: 8px; align-items: center; color: var(--danger, #b91c1c); padding: 16px; }
  `],
})
export class LtiDeeplinkPage {
  private api = inject(LtiApi);
  private session = new URLSearchParams(location.search).get('session') ?? '';
  protected readonly courses = signal<DeepLinkCourse[]>([]);
  protected readonly picked = signal(new Set<number>());
  protected readonly error = signal<string | null>(null);
  protected readonly sending = signal(false);
  protected q = '';
  protected readonly label = classLabel;

  constructor() {
    if (!this.session) { this.error.set('This page must be opened from your LMS.'); return; }
    this.api.deepLinkCourses(this.session).subscribe({
      next: c => this.courses.set(c),
      error: () => this.error.set('This course picker has expired. Close it and choose "Add activity" in your LMS again.'),
    });
  }

  protected filtered() {
    const q = this.q.trim().toLowerCase();
    return q ? this.courses().filter(c => c.title.toLowerCase().includes(q)) : this.courses();
  }

  protected toggle(id: number) {
    const s = new Set(this.picked());
    s.has(id) ? s.delete(id) : s.add(id);
    this.picked.set(s);
  }

  protected send() {
    this.sending.set(true);
    this.api.deepLinkRespond(this.session, [...this.picked()]).subscribe({
      next: r => postForm(r.returnUrl, { JWT: r.jwt }),
      error: () => this.sending.set(false),
    });
  }
}
