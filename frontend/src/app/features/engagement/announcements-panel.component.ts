import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Announcement } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { EngagementApi } from '../../data/engagement.api';
import { AvatarComponent } from '../../shared/account-ui';
import { UI } from '../../shared/ui';

/** Course announcements: learners read; the instructor (canPost) also writes, edits and deletes. */
@Component({
  selector: 'app-announcements-panel',
  imports: [FormsModule, AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (canPost()) {
      <form class="card compose stack" (ngSubmit)="save()" #f="ngForm">
        <div class="row"><app-icon name="megaphone" /><strong>{{ editing() ? 'Edit announcement' : 'New announcement' }}</strong>
          <span class="spacer"></span><span class="faint small">Every enrolled learner is notified</span></div>
        <input class="input" name="t" [(ngModel)]="form.title" required maxlength="200" placeholder="Title, e.g. Mock exam on Friday" />
        <textarea class="input" name="b" rows="4" [(ngModel)]="form.body" required maxlength="10000"
                  placeholder="Write your message to the class…"></textarea>
        <div class="row"><span class="spacer"></span>
          @if (editing()) { <button class="btn btn-ghost" type="button" (click)="cancel()">Cancel</button> }
          <button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()"><app-icon name="send" [size]="16" /> {{ editing() ? 'Save' : 'Post' }}</button>
        </div>
      </form>
    }

    @if (loading() && !items().length) { <div class="skeleton" style="height:120px"></div> }
    @for (a of items(); track a.id) {
      <article class="card ann">
        <header class="row">
          <app-avatar [name]="a.authorName" [src]="a.authorAvatarUrl" />
          <div class="stack-sm" style="gap:0;flex:1;min-width:0"><strong>{{ a.authorName }}</strong>
            <span class="faint small">{{ a.createdAt | ago }}{{ a.updatedAt !== a.createdAt ? ' · edited' : '' }}</span></div>
          @if (canPost()) {
            <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="edit(a)" aria-label="Edit"><app-icon name="pencil" [size]="15" /></button>
            <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="remove(a)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button>
          }
        </header>
        <h3>{{ a.title }}</h3>
        <p class="body">{{ a.body }}</p>
      </article>
    } @empty {
      @if (!loading()) { <div class="card"><app-empty icon="megaphone" title="No announcements yet"
        [text]="canPost() ? 'Post updates, reminders and exam dates for your learners.' : 'Your instructor\\'s updates will appear here.'" /></div> }
    }
    <app-paginator class="flat" [page]="page()" [size]="size" [total]="total()" (pageChange)="load($event)" />
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 14px; }
    .compose textarea { resize: vertical; }
    .ann { display: flex; flex-direction: column; gap: 10px; }
    .body { white-space: pre-wrap; margin: 0; color: var(--text-muted); line-height: 1.6; }
  `],
})
export class AnnouncementsPanelComponent {
  private api = inject(EngagementApi);
  private toast = inject(ToastService);

  readonly courseId = input.required<number>();
  readonly canPost = input(false);

  protected readonly items = signal<Announcement[]>([]);
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly editing = signal<Announcement | null>(null);
  protected readonly size = 10;
  protected form = { title: '', body: '' };

  constructor() {
    effect(() => { this.courseId(); this.load(0); });
  }

  load(page: number) {
    this.loading.set(true);
    this.api.announcements(this.courseId(), page, this.size).subscribe({
      next: p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  protected edit(a: Announcement) {
    this.editing.set(a);
    this.form = { title: a.title, body: a.body };
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  protected cancel() {
    this.editing.set(null);
    this.form = { title: '', body: '' };
  }

  protected save() {
    this.busy.set(true);
    const e = this.editing();
    const req = e ? this.api.updateAnnouncement(e.id, this.form) : this.api.postAnnouncement(this.courseId(), this.form);
    req.subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success(e ? 'Announcement updated' : 'Announcement posted — learners have been notified');
        this.cancel();
        this.load(e ? this.page() : 0);
      },
      error: () => this.busy.set(false),
    });
  }

  protected remove(a: Announcement) {
    if (!confirm(`Delete “${a.title}”?`)) return;
    this.api.deleteAnnouncement(a.id).subscribe(() => { this.toast.success('Announcement deleted'); this.load(this.page()); });
  }
}
