import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Review, ReviewSummary } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { ContentApi } from '../../data/content.api';
import { AvatarComponent } from '../../shared/account-ui';
import { StarsComponent } from '../../shared/stars.component';
import { UI } from '../../shared/ui';

/** Rating summary, star filter, review list, the learner's own review form and instructor replies. */
@Component({
  selector: 'app-course-reviews',
  imports: [FormsModule, StarsComponent, AvatarComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <div class="card-head"><h2>Student reviews</h2></div>
      @if (summary(); as s) {
        <div class="top">
          <div class="score">
            <strong>{{ s.average ?? '–' }}</strong>
            <app-stars [value]="s.average ?? 0" [size]="20" />
            <span class="muted small">{{ s.count }} rating{{ s.count === 1 ? '' : 's' }}</span>
          </div>
          <div class="bars">
            @for (n of [5, 4, 3, 2, 1]; track n) {
              <button class="bar-row" [class.active]="filter() === n" (click)="setFilter(n)" type="button">
                <span class="progress" style="flex:1"><span [style.width.%]="pct(s, n)"></span></span>
                <app-stars [value]="n" [size]="12" />
                <span class="faint small" style="width:34px;text-align:right">{{ pct(s, n) }}%</span>
              </button>
            }
          </div>
        </div>

        @if (s.canReview) {
          <form class="mine" (ngSubmit)="save()">
            <div class="row wrap"><strong>{{ s.mine ? 'Your review' : 'Rate this course' }}</strong>
              <app-stars [(value)]="rating" [editable]="true" [size]="26" /></div>
            <textarea class="textarea" name="comment" [(ngModel)]="comment" maxlength="2000" rows="3"
                      placeholder="What did you like? What could be better?"></textarea>
            <div class="row"><span class="spacer"></span>
              @if (s.mine) { <button class="btn btn-ghost btn-sm" type="button" (click)="remove()">Delete</button> }
              <button class="btn btn-primary btn-sm" type="submit" [disabled]="!rating()">{{ s.mine ? 'Update review' : 'Post review' }}</button>
            </div>
          </form>
        }
      }

      <div class="list">
        @for (r of reviews(); track r.id) {
          <article class="review">
            <app-avatar [name]="r.userName" [src]="r.userAvatarUrl" [size]="40" />
            <div class="body">
              <div class="row wrap" style="gap:8px"><strong>{{ r.userName }}</strong><app-stars [value]="r.rating" [size]="13" />
                <span class="faint small">{{ r.createdAt | ago }}</span></div>
              @if (r.comment) { <p>{{ r.comment }}</p> }
              @if (r.reply) {
                <div class="reply"><span class="small strong">Instructor response</span><p>{{ r.reply }}</p></div>
              } @else if (canManage()) {
                @if (replying() === r.id) {
                  <div class="row" style="margin-top:8px">
                    <input class="input" [(ngModel)]="replyText" name="reply" placeholder="Write a reply…" />
                    <button class="btn btn-primary btn-sm" (click)="sendReply(r)" [disabled]="!replyText.trim()">Reply</button>
                  </div>
                } @else { <button class="btn btn-ghost btn-sm" (click)="replying.set(r.id)"><app-icon name="reply" [size]="14" /> Reply</button> }
              }
            </div>
          </article>
        } @empty { <p class="muted small">{{ filter() ? 'No reviews with ' + filter() + ' stars.' : 'No reviews yet — be the first!' }}</p> }
      </div>
      @if (hasMore()) { <button class="btn btn-outline btn-sm" (click)="more()">Show more reviews</button> }
    </section>
  `,
  styles: [`
    .top { display: grid; grid-template-columns: 170px 1fr; gap: 24px; align-items: center; margin-bottom: 18px; }
    .score { display: flex; flex-direction: column; align-items: center; gap: 4px; }
    .score strong { font-size: 3rem; font-weight: 800; color: #b9770e; line-height: 1; }
    .bars { display: flex; flex-direction: column; gap: 6px; }
    .bar-row { display: flex; align-items: center; gap: 10px; border: 0; background: none; padding: 2px 4px; border-radius: 6px; cursor: pointer; color: inherit; }
    .bar-row.active, .bar-row:hover { background: var(--surface-2); }
    .bar-row .progress span { background: #f5a524; }
    .mine { display: flex; flex-direction: column; gap: 10px; padding: 16px; border-radius: var(--radius); background: var(--surface-2); margin-bottom: 18px; }
    .list { display: flex; flex-direction: column; }
    .review { display: flex; gap: 12px; padding: 14px 0; border-top: 1px solid var(--border); }
    .body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 6px; }
    .body p { white-space: pre-line; }
    .reply { padding: 10px 12px; border-left: 3px solid var(--primary); background: var(--primary-soft); border-radius: 0 10px 10px 0; }
    @media (max-width: 600px) { .top { grid-template-columns: 1fr; } }
  `],
})
export class CourseReviewsComponent {
  private api = inject(ContentApi);
  private toast = inject(ToastService);

  readonly courseId = input.required<number>();
  readonly canManage = input(false);
  protected readonly summary = signal<ReviewSummary | null>(null);
  protected readonly reviews = signal<Review[]>([]);
  protected readonly filter = signal<number | null>(null);
  protected readonly hasMore = signal(false);
  protected readonly replying = signal<number | null>(null);
  protected readonly rating = signal<number | null>(0);
  protected comment = '';
  protected replyText = '';
  private page = 0;

  constructor() {
    effect(() => { this.courseId(); this.reload(); });
  }

  protected pct(s: ReviewSummary, n: number) {
    return s.count ? Math.round(((s.distribution[n] ?? 0) * 100) / s.count) : 0;
  }

  protected setFilter(n: number) {
    this.filter.set(this.filter() === n ? null : n);
    this.load(0);
  }

  protected save() {
    this.api.saveReview(this.courseId(), this.rating()!, this.comment.trim() || null).subscribe(() => {
      this.toast.success('Thanks for your review!');
      this.reload();
    });
  }

  protected remove() {
    this.api.deleteReview(this.courseId()).subscribe(() => { this.comment = ''; this.rating.set(0); this.reload(); });
  }

  protected sendReply(r: Review) {
    this.api.reply(r.id, this.replyText.trim()).subscribe(updated => {
      this.reviews.update(list => list.map(x => (x.id === r.id ? updated : x)));
      this.replying.set(null);
      this.replyText = '';
    });
  }

  protected more() { this.load(this.page + 1); }

  private reload() {
    this.api.reviewSummary(this.courseId()).subscribe(s => {
      this.summary.set(s);
      this.rating.set(s.mine?.rating ?? 0);
      this.comment = s.mine?.comment ?? '';
    });
    this.load(0);
  }

  private load(page: number) {
    this.api.reviews(this.courseId(), page, this.filter()).subscribe(p => {
      this.page = page;
      this.reviews.update(l => (page === 0 ? p.content : [...l, ...p.content]));
      this.hasMore.set(page + 1 < p.totalPages);
    });
  }
}
