import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AppNotification } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { EngagementApi } from '../../data/engagement.api';
import { UI } from '../../shared/ui';
import { notificationIcon, openNotificationLink } from './notification-utils';

/** Full notification history with unread filter, paging, mark-read and clean-up. */
@Component({
  selector: 'app-notifications-page',
  imports: [...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Inbox" title="Notifications" [subtitle]="total() + (unreadOnly() ? ' unread' : ' notifications')">
        <div class="seg">
          <button class="btn btn-sm" type="button" [class.btn-primary]="!unreadOnly()" [class.btn-ghost]="unreadOnly()" (click)="setUnread(false)">All</button>
          <button class="btn btn-sm" type="button" [class.btn-primary]="unreadOnly()" [class.btn-ghost]="!unreadOnly()" (click)="setUnread(true)">Unread</button>
        </div>
        <button class="btn btn-outline" type="button" (click)="readAll()"><app-icon name="check-check" [size]="16" /> Mark all read</button>
        <button class="btn btn-ghost" type="button" (click)="clearRead()"><app-icon name="trash-2" [size]="16" /> Clear read</button>
      </app-page-header>

      <div class="card pad-0">
        @if (loading() && !items().length) { <div class="skeleton" style="height:240px;margin:16px"></div> }
        @for (n of items(); track n.id) {
          <div class="item" [class.unread]="!n.read">
            <span class="ico"><app-icon [name]="icon(n)" [size]="18" /></span>
            <button class="txt" type="button" (click)="open(n)">
              <strong>{{ n.title }}</strong>
              @if (n.body) { <span class="muted">{{ n.body }}</span> }
              <span class="faint small">{{ n.createdAt | ago }}</span>
            </button>
            <div class="acts">
              @if (!n.read) { <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="markRead(n)" title="Mark read" aria-label="Mark read"><app-icon name="check" [size]="16" /></button> }
              <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="remove(n)" title="Delete" aria-label="Delete"><app-icon name="x" [size]="16" /></button>
            </div>
          </div>
        } @empty {
          @if (!loading()) { <app-empty icon="bell" [title]="unreadOnly() ? 'No unread notifications' : 'No notifications yet'" text="Course updates, answers, certificates and payments will appear here." /> }
        }
        <app-paginator [page]="page()" [size]="size()" [total]="total()" [sizes]="[10, 20, 50]"
                       (pageChange)="load($event)" (sizeChange)="size.set($event); load(0)" />
      </div>
    </div>
  `,
  styles: [`
    .seg { display: inline-flex; gap: 4px; padding: 3px; border: 1px solid var(--border); border-radius: 10px; }
    .item { display: flex; gap: 14px; align-items: flex-start; padding: 14px 16px; border-bottom: 1px solid var(--border); }
    .item.unread { background: var(--primary-soft); }
    .ico { flex: none; width: 38px; height: 38px; border-radius: 11px; display: grid; place-items: center; background: var(--surface-2); color: var(--primary); }
    .txt { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; text-align: left; background: none; border: 0; color: inherit; cursor: pointer; padding: 0; }
    .txt:hover strong { text-decoration: underline; }
    .acts { display: flex; gap: 2px; }
  `],
})
export class NotificationsPage {
  private api = inject(EngagementApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  protected readonly items = signal<AppNotification[]>([]);
  protected readonly page = signal(0);
  protected readonly size = signal(20);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly unreadOnly = signal(false);
  protected readonly icon = notificationIcon;

  constructor() { this.load(0); }

  protected load(page: number) {
    this.loading.set(true);
    this.api.notifications(page, this.size(), this.unreadOnly()).subscribe({
      next: p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  protected setUnread(v: boolean) { this.unreadOnly.set(v); this.load(0); }

  protected open(n: AppNotification) {
    if (!n.read) this.api.markRead(n.id).subscribe();
    openNotificationLink(this.router, n.link);
  }

  protected markRead(n: AppNotification) {
    this.api.markRead(n.id).subscribe(() => {
      if (this.unreadOnly()) this.load(this.page());
      else this.items.update(list => list.map(x => (x.id === n.id ? { ...x, read: true } : x)));
    });
  }

  protected readAll() { this.api.markAllRead().subscribe(() => { this.toast.success('All caught up'); this.load(0); }); }

  protected clearRead() { this.api.clearRead().subscribe(() => { this.toast.success('Read notifications cleared'); this.load(0); }); }

  protected remove(n: AppNotification) { this.api.deleteNotification(n.id).subscribe(() => this.load(this.page())); }
}
