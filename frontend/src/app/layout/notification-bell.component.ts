import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { AppNotification } from '../core/models';
import { EngagementApi } from '../data/engagement.api';
import { IconComponent } from '../shared/icon.component';
import { FORMAT_PIPES } from '../shared/format';
import { notificationIcon, openNotificationLink } from '../features/notifications/notification-utils';

const POLL_MS = 60_000;

/** Bell with unread badge; the dropdown shows the latest notifications. Polls while the tab is visible. */
@Component({
  selector: 'app-notification-bell',
  imports: [IconComponent, RouterLink, ...FORMAT_PIPES],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:click)': 'outside($event)', '(document:keydown.escape)': 'open.set(false)' },
  template: `
    <button class="btn btn-ghost btn-icon bell" type="button" (click)="toggle()" [attr.aria-expanded]="open()"
            [attr.aria-label]="unread() ? unread() + ' unread notifications' : 'Notifications'">
      <app-icon [name]="unread() ? 'bell-ring' : 'bell'" />
      @if (unread()) { <span class="count">{{ unread() > 99 ? '99+' : unread() }}</span> }
    </button>
    @if (open()) {
      <div class="panel" role="dialog" aria-label="Notifications">
        <div class="head">
          <strong>Notifications</strong>
          <span class="spacer"></span>
          @if (unread()) { <button class="btn btn-ghost btn-sm" type="button" (click)="readAll()">Mark all read</button> }
        </div>
        <div class="list">
          @if (loading()) { <div class="state muted small">Loading…</div> }
          @for (n of items(); track n.id) {
            <button class="item" type="button" [class.unread]="!n.read" (click)="openItem(n)">
              <span class="ico" [attr.data-type]="n.type"><app-icon [name]="icon(n)" [size]="16" /></span>
              <span class="txt">
                <span class="t">{{ n.title }}</span>
                @if (n.body) { <span class="b">{{ n.body }}</span> }
                <span class="faint small">{{ n.createdAt | ago }}</span>
              </span>
              @if (!n.read) { <span class="dot" aria-label="Unread"></span> }
            </button>
          } @empty {
            @if (!loading()) { <div class="state"><app-icon name="bell" [size]="22" /><span class="muted small">You're all caught up</span></div> }
          }
        </div>
        <a class="foot" routerLink="/notifications" (click)="open.set(false)">See all notifications</a>
      </div>
    }
  `,
  styles: [`
    :host { position: relative; display: inline-flex; }
    .bell { position: relative; }
    .count { position: absolute; top: 2px; right: 0; min-width: 18px; height: 18px; padding: 0 5px; border-radius: 9px;
      background: var(--danger); color: #fff; font-size: .68rem; font-weight: 700; display: grid; place-items: center; }
    .panel { position: absolute; right: -60px; top: calc(100% + 8px); width: min(380px, calc(100vw - 24px)); z-index: 60;
      background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: var(--shadow-lg);
      display: flex; flex-direction: column; animation: fade-up .18s var(--ease); }
    @media (min-width: 640px) { .panel { right: 0; } }
    .head { display: flex; align-items: center; padding: 12px 14px; border-bottom: 1px solid var(--border); }
    .list { max-height: 420px; overflow: auto; }
    .item { display: flex; gap: 10px; width: 100%; text-align: left; padding: 11px 14px; border: 0; background: none; color: inherit;
      cursor: pointer; border-bottom: 1px solid var(--border); align-items: flex-start; }
    .item:hover { background: var(--surface-2); }
    .item.unread { background: var(--primary-soft); }
    .ico { flex: none; width: 30px; height: 30px; border-radius: 9px; display: grid; place-items: center; background: var(--surface-2); color: var(--primary); }
    .txt { display: flex; flex-direction: column; gap: 2px; min-width: 0; flex: 1; }
    .t { font-weight: 600; font-size: .9rem; }
    .b { font-size: .84rem; color: var(--text-muted); display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
    .dot { flex: none; width: 8px; height: 8px; border-radius: 50%; background: var(--primary); margin-top: 6px; }
    .state { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 28px; color: var(--text-faint); }
    .foot { padding: 11px; text-align: center; font-weight: 600; font-size: .88rem; }
  `],
})
export class NotificationBellComponent {
  private api = inject(EngagementApi);
  private auth = inject(AuthService);
  private router = inject(Router);
  private host = inject(ElementRef<HTMLElement>);

  protected readonly open = signal(false);
  protected readonly unread = signal(0);
  protected readonly items = signal<AppNotification[]>([]);
  protected readonly loading = signal(false);
  protected readonly icon = notificationIcon;

  constructor() {
    const timer = setInterval(() => { if (document.visibilityState === 'visible') this.refreshCount(); }, POLL_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
    effect(() => { if (this.auth.isLoggedIn()) this.refreshCount(); else this.unread.set(0); });
  }

  protected toggle() {
    this.open.update(o => !o);
    if (this.open()) this.loadLatest();
  }

  protected outside(e: Event) {
    if (this.open() && !this.host.nativeElement.contains(e.target as Node)) this.open.set(false);
  }

  protected openItem(n: AppNotification) {
    this.open.set(false);
    if (!n.read) {
      this.api.markRead(n.id).subscribe();
      this.items.update(list => list.map(x => (x.id === n.id ? { ...x, read: true } : x)));
      this.unread.update(c => Math.max(0, c - 1));
    }
    openNotificationLink(this.router, n.link);
  }

  protected readAll() {
    this.api.markAllRead().subscribe(() => {
      this.unread.set(0);
      this.items.update(list => list.map(x => ({ ...x, read: true })));
    });
  }

  private refreshCount() {
    if (!this.auth.isLoggedIn()) return;
    this.api.unreadCount().subscribe({ next: r => this.unread.set(r.count), error: () => {} });
  }

  private loadLatest() {
    this.loading.set(true);
    this.api.notifications(0, 8).subscribe({
      next: p => { this.items.set(p.content); this.loading.set(false); this.refreshCount(); },
      error: () => this.loading.set(false),
    });
  }
}
