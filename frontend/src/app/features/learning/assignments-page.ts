import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { ToastService } from '../../core/toast.service';
import { AssignmentView, AssignmentsApi } from '../../data/assignments.api';
import { UI } from '../../shared/ui';

/** Learning › Assignments: homework from every course — to do, handed in and marked — and the hand-in form. */
@Component({
  selector: 'app-assignments-page',
  imports: [FormsModule, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Learning" title="Assignments" subtitle="Homework set by your teachers. Hand it in before the due date." />

      @if (list(); as all) {
        <div class="tabs" style="margin:18px 0 14px">
          <button class="tab" [class.active]="tab() === 'todo'" (click)="tab.set('todo')">To do <span class="count">{{ todo().length }}</span></button>
          <button class="tab" [class.active]="tab() === 'submitted'" (click)="tab.set('submitted')">Handed in <span class="count">{{ submitted().length }}</span></button>
          <button class="tab" [class.active]="tab() === 'graded'" (click)="tab.set('graded')">Marked <span class="count">{{ graded().length }}</span></button>
        </div>
        @let shown = tab() === 'todo' ? todo() : tab() === 'submitted' ? submitted() : graded();
        @if (!shown.length) {
          <app-empty icon="clipboard-check" [title]="tab() === 'todo' ? 'Nothing to do — well done!' : 'Nothing here yet'"
            [text]="tab() === 'todo' ? 'New assignments from your teachers appear here.' : ''" />
        } @else {
          <div class="list">
            @for (a of shown; track a.id) {
              <button type="button" class="card item" (click)="open(a)">
                <div class="when" [class.late]="a.overdue && !a.mine">
                  @if (a.dueAt) { <strong>{{ a.dueAt | date: 'd' }}</strong><span>{{ a.dueAt | date: 'MMM' }}</span> }
                  @else { <app-icon name="clipboard-list" [size]="20" /> }
                </div>
                <div class="body">
                  <strong>{{ a.title }}</strong>
                  <span class="small muted">{{ a.courseTitle }}</span>
                  <span class="small" [class.danger]="a.overdue && !a.mine">{{ dueText(a) }}</span>
                </div>
                @if (a.mine?.status === 'GRADED') { <span class="score">{{ a.mine!.points }}/{{ a.maxPoints }}</span> }
                @else if (a.mine) { <span class="badge info">{{ a.mine.late ? 'Handed in late' : 'Handed in' }}</span> }
                @else if (a.overdue) { <span class="badge danger">{{ a.allowLate ? 'Overdue' : 'Closed' }}</span> }
                <app-icon name="chevron-right" [size]="18" />
              </button>
            }
          </div>
        }
      } @else { <div class="skeleton" style="height:260px"></div> }
    </div>

    <app-modal [title]="current()?.title ?? ''" [open]="!!current()" (closed)="current.set(null)" [width]="680">
      @if (current(); as a) {
        <div class="stack">
          <div class="row wrap small muted" style="gap:10px">
            <span>{{ a.courseTitle }}</span>
            @if (a.lessonTitle) { <span>· {{ a.lessonTitle }}</span> }
            <span>· {{ a.maxPoints }} points</span>
            <span [class.danger]="a.overdue && !a.mine">· {{ dueText(a) }}</span>
          </div>
          @if (a.instructions) { <div class="instructions">{{ a.instructions }}</div> }
          @if (a.attachmentUrl) { <a class="btn btn-outline btn-sm file" [href]="a.attachmentUrl" target="_blank" rel="noopener"><app-icon name="paperclip" [size]="14" /> {{ a.attachmentName }}</a> }

          @if (a.mine; as m) {
            <div class="mine">
              <div class="row" style="gap:8px"><strong>Your work</strong>
                <span class="faint small">handed in {{ m.submittedAt | date: 'd MMM, HH:mm' }}{{ m.late ? ' (late)' : '' }}</span></div>
              @if (m.body) { <p class="answer">{{ m.body }}</p> }
              @if (m.fileUrl) { <a [href]="m.fileUrl" target="_blank" rel="noopener" class="small"><app-icon name="paperclip" [size]="13" /> {{ m.fileName }}</a> }
              @if (m.status === 'GRADED') {
                <div class="grade">
                  <div class="pts"><strong>{{ m.points }}</strong><span>/ {{ m.maxPoints }}</span></div>
                  <div>@if (m.feedback) { <p class="fb">{{ m.feedback }}</p> } @else { <p class="faint small">No written feedback.</p> }
                    <span class="faint small">Marked {{ m.gradedAt | date: 'd MMM' }}</span></div>
                </div>
              }
            </div>
          }

          @if (canSubmit(a)) {
            <div class="field"><label for="ans">{{ a.mine ? 'Update your answer' : 'Your answer' }}</label>
              <textarea id="ans" class="textarea" rows="6" [(ngModel)]="answer" maxlength="50000" placeholder="Type your answer here, or attach a file below."></textarea></div>
            <div class="field"><label for="f">Attach a file <span class="faint">(optional, up to 25 MB — PDF, Word, Excel, PowerPoint, images, zip)</span></label>
              <input id="f" type="file" class="input" (change)="pick($event)" /></div>
            @if (a.overdue) { <p class="warn small">The due date has passed — this will be marked as late.</p> }
            <div class="row"><span class="spacer"></span>
              <button class="btn btn-primary" type="button" (click)="submit(a)" [disabled]="busy() || (!answer.trim() && !file && !a.mine?.fileUrl)">
                <app-icon name="send" [size]="15" /> {{ busy() ? 'Handing in…' : a.mine ? 'Hand in again' : 'Hand in' }}</button></div>
          } @else if (!a.mine && a.overdue && !a.allowLate) {
            <p class="warn small">This assignment closed on {{ a.dueAt | date: 'd MMM, HH:mm' }} and no longer accepts work.</p>
          }
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .count { margin-left: 6px; font-size: .75rem; padding: 1px 7px; border-radius: 999px; background: var(--surface-3); }
    .list { display: flex; flex-direction: column; gap: 10px; }
    .item { display: flex; align-items: center; gap: 14px; text-align: left; cursor: pointer; width: 100%; font: inherit; color: inherit; }
    .item:hover { border-color: var(--primary); }
    .when { width: 52px; height: 52px; border-radius: 12px; background: var(--primary-soft); color: var(--primary); display: flex; flex-direction: column;
      align-items: center; justify-content: center; flex-shrink: 0; line-height: 1.05; }
    .when strong { font-size: 1.2rem; } .when span { font-size: .7rem; text-transform: uppercase; }
    .when.late { background: var(--danger-soft); color: var(--danger); }
    .body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
    .danger { color: var(--danger); }
    .score { font-weight: 800; font-size: 1.05rem; color: var(--success); }
    .instructions { white-space: pre-wrap; padding: 12px 14px; border-radius: var(--radius-sm); background: var(--surface-2); line-height: 1.55; }
    .file { align-self: flex-start; }
    .mine { display: flex; flex-direction: column; gap: 8px; padding: 12px 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); }
    .answer { white-space: pre-wrap; margin: 0; }
    .grade { display: flex; gap: 14px; align-items: flex-start; padding-top: 8px; border-top: 1px solid var(--border); }
    .pts { display: flex; align-items: baseline; gap: 3px; color: var(--success); }
    .pts strong { font-size: 1.8rem; }
    .fb { margin: 0 0 4px; white-space: pre-wrap; }
    .warn { padding: 8px 10px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); margin: 0; }
  `],
})
export class AssignmentsPage {
  private api = inject(AssignmentsApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  protected readonly list = signal<AssignmentView[] | null>(null);
  protected readonly tab = signal<'todo' | 'submitted' | 'graded'>('todo');
  protected readonly current = signal<AssignmentView | null>(null);
  protected readonly busy = signal(false);
  protected readonly todo = computed(() => (this.list() ?? []).filter(a => !a.mine && !(a.overdue && !a.allowLate)).concat(
    (this.list() ?? []).filter(a => !a.mine && a.overdue && !a.allowLate)));
  protected readonly submitted = computed(() => (this.list() ?? []).filter(a => a.mine && a.mine.status !== 'GRADED'));
  protected readonly graded = computed(() => (this.list() ?? []).filter(a => a.mine?.status === 'GRADED'));
  protected answer = '';
  protected file: File | null = null;

  constructor() { this.load(Number(this.route.snapshot.queryParamMap.get('open')) || null); }

  private load(openId: number | null = null) {
    this.api.mine().subscribe(l => {
      this.list.set(l);
      if (openId) { const a = l.find(x => x.id === openId); if (a) this.open(a); }
    });
  }

  protected open(a: AssignmentView) {
    this.answer = a.mine?.body ?? '';
    this.file = null;
    this.current.set(a);
    if (a.mine?.status === 'GRADED') this.tab.set('graded'); else if (a.mine) this.tab.set('submitted');
  }

  protected canSubmit(a: AssignmentView) {
    if (a.mine?.status === 'GRADED') return false;
    return !(a.overdue && !a.allowLate);
  }

  protected dueText(a: AssignmentView) {
    if (!a.dueAt) return 'No due date';
    const due = new Date(a.dueAt), ms = due.getTime() - Date.now(), day = 86400e3;
    if (ms < 0) return `Was due ${due.toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}`;
    if (ms < day) return `Due in ${Math.max(1, Math.round(ms / 3600e3))} h`;
    return `Due in ${Math.round(ms / day)} day${Math.round(ms / day) === 1 ? '' : 's'}`;
  }

  protected pick(e: Event) {
    const f = (e.target as HTMLInputElement).files?.[0] ?? null;
    if (f && f.size > 25 * 1024 * 1024) { this.toast.error('Files can be at most 25 MB'); (e.target as HTMLInputElement).value = ''; return; }
    this.file = f;
  }

  protected submit(a: AssignmentView) {
    this.busy.set(true);
    this.api.submit(a.id, this.answer.trim(), this.file).subscribe({
      next: s => {
        this.busy.set(false);
        this.toast.success(s.late ? 'Handed in (late)' : 'Handed in — your teacher has been told');
        this.current.set(null);
        this.tab.set('submitted');
        this.load();
      },
      error: () => this.busy.set(false),
    });
  }
}
