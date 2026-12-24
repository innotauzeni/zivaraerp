import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { LoginEvent, Session } from '../core/models';
import { IconComponent } from './icon.component';
import { initials } from './format';

/** Photo when there is one, otherwise initials on the brand gradient. */
@Component({
  selector: 'app-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (src()) { <img [src]="src()" [alt]="name()" [style.width.px]="size()" [style.height.px]="size()" /> }
    @else { <span class="avatar" [style.width.px]="size()" [style.height.px]="size()" [style.font-size.px]="size() * 0.36">{{ letters() }}</span> }
  `,
  styles: [`
    :host { display: inline-flex; flex: none; }
    img { border-radius: 50%; object-fit: cover; display: block; }
  `],
})
export class AvatarComponent {
  readonly name = input<string | null | undefined>('');
  readonly src = input<string | null | undefined>(null);
  readonly size = input(36);
  protected readonly letters = computed(() => initials(this.name()));
}

/** "Chrome on Windows" from a user-agent string (good enough for a device list). */
export function describeAgent(ua: string | null | undefined): { label: string; icon: string } {
  if (!ua) return { label: 'Unknown device', icon: 'monitor' };
  const browser = /Edg\//.test(ua) ? 'Edge' : /OPR\//.test(ua) ? 'Opera' : /Chrome\//.test(ua) ? 'Chrome'
    : /Firefox\//.test(ua) ? 'Firefox' : /Safari\//.test(ua) ? 'Safari' : /curl|Smoke|Postman|okhttp/i.test(ua) ? 'API client' : 'Browser';
  const os = /Windows/.test(ua) ? 'Windows' : /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS'
    : /Mac OS/.test(ua) ? 'macOS' : /Linux/.test(ua) ? 'Linux' : '';
  const mobile = /Android|iPhone|iPad|Mobile/.test(ua);
  return { label: os ? `${browser} on ${os}` : browser, icon: mobile ? 'smartphone' : 'monitor' };
}

/** Sign-in history table, shared by the profile page and the admin user page. */
@Component({
  selector: 'app-login-history',
  imports: [IconComponent, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="table-wrap">
      <table class="table">
        <thead><tr><th>When</th><th>Result</th><th>Device</th><th>IP address</th></tr></thead>
        <tbody>
          @for (e of events(); track e.id) {
            <tr>
              <td class="small">{{ e.createdAt | date: 'medium' }}</td>
              <td>@if (e.success) { <span class="badge success"><app-icon name="circle-check" [size]="13" /> Signed in</span> }
                  @else { <span class="badge danger"><app-icon name="circle-x" [size]="13" /> {{ e.reason || 'Failed' }}</span> }</td>
              <td class="small"><span class="row" style="gap:6px"><app-icon [name]="agent(e.userAgent).icon" [size]="15" class="muted" /> {{ agent(e.userAgent).label }}</span></td>
              <td class="mono small">{{ e.ipAddress || '—' }}</td>
            </tr>
          } @empty { <tr><td colspan="4" class="muted">No sign-in activity yet.</td></tr> }
        </tbody>
      </table>
    </div>
  `,
})
export class LoginHistoryComponent {
  readonly events = input.required<LoginEvent[]>();
  protected readonly agent = describeAgent;
}

/** Signed-in devices list with a per-device sign-out button. */
@Component({
  selector: 'app-session-list',
  imports: [IconComponent, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (s of sessions(); track s.id) {
      <div class="kv">
        <span class="row"><span class="dev"><app-icon [name]="agent(s.userAgent).icon" [size]="18" /></span>
          <span class="stack-sm" style="gap:0"><strong>{{ agent(s.userAgent).label }}</strong>
            <span class="faint small">{{ s.ipAddress || 'unknown IP' }} · signed in {{ s.createdAt | date: 'medium' }}</span></span></span>
        @if (canRevoke()) { <button class="btn btn-outline btn-sm" type="button" (click)="revoke.emit(s)">Sign out</button> }
      </div>
    } @empty { <p class="muted small">No active sessions.</p> }
  `,
  styles: [`.dev { width: 38px; height: 38px; border-radius: 10px; display: grid; place-items: center; background: var(--surface-2); color: var(--text-muted); }`],
})
export class SessionListComponent {
  readonly sessions = input.required<Session[]>();
  readonly canRevoke = input(false);
  readonly revoke = output<Session>();
  protected readonly agent = describeAgent;
}
