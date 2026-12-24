import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime } from 'rxjs';
import { DeliveryStatus, WebhookDelivery, WebhookDeliveryDetail, WebhookEndpoint, WebhookEventInfo } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { IntegrationApi } from '../../data/integration.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI, groupEvents, statusTone } from './integration-ui';

/** Every webhook call: status, response, payload; resend any of them. */
@Component({
  selector: 'app-deliveries-page',
  imports: [FormsModule, DatePipe, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Webhooks" title="Delivery logs" [subtitle]="total() + ' deliveries · kept for 30 days'">
        <button class="btn btn-outline" type="button" (click)="load(page())"><app-icon name="refresh-cw" [size]="16" /> Refresh</button>
      </app-page-header>
      <div class="card pad-0">
        <div class="row toolbar">
          <div class="input-group grow"><app-icon class="icon-left" name="search" [size]="16" />
            <input class="input" placeholder="Document id or text in payload" (input)="search$.next($any($event.target).value)" /></div>
          <select class="select" style="width:200px" [ngModel]="endpointId()" (ngModelChange)="endpointId.set($event); load(0)" aria-label="Endpoint">
            <option [ngValue]="null">All endpoints</option>
            @for (e of endpoints(); track e.id) { <option [ngValue]="e.id">{{ e.name }}</option> }
          </select>
          <select class="select" style="width:200px" [ngModel]="event()" (ngModelChange)="event.set($event); load(0)" aria-label="Event">
            <option value="">All events</option>
            @for (g of groups(); track g.group) { <optgroup [label]="g.group">@for (e of g.events; track e.name) { <option [value]="e.name">{{ e.name }}</option> }</optgroup> }
          </select>
          <select class="select" style="width:150px" [ngModel]="status()" (ngModelChange)="status.set($event); load(0)" aria-label="Status">
            <option value="">Any status</option><option value="SUCCESS">Success</option><option value="RETRYING">Retrying</option>
            <option value="FAILED">Failed</option><option value="PENDING">Pending</option>
          </select>
        </div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Status</th><th>Event</th><th>Document</th><th>Endpoint</th><th>Response</th><th>Attempts</th><th>Time</th></tr></thead>
            <tbody>
              @for (d of items(); track d.id) {
                <tr class="clickable" (click)="open(d)">
                  <td><span class="badge" [class]="'badge ' + tone(d.status)">{{ d.status }}</span></td>
                  <td><strong>{{ d.eventType }}</strong><br /><span class="faint small">{{ d.documentType }}</span></td>
                  <td class="mono small">{{ d.documentId ?? '—' }}@if (d.companyId) { <br /><span class="faint">company {{ d.companyId }}</span> }</td>
                  <td class="small">{{ d.endpointName }}</td>
                  <td class="small">@if (d.responseStatus) { HTTP {{ d.responseStatus }} } @else if (d.error) { <span class="danger-text">{{ d.error }}</span> } @else { — }
                    @if (d.durationMs !== null) { <span class="faint"> · {{ d.durationMs }} ms</span> }</td>
                  <td class="small">{{ d.attempts }}@if (d.nextAttemptAt) { <br /><span class="faint">next {{ d.nextAttemptAt | date: 'shortTime' }}</span> }</td>
                  <td class="small" [title]="d.createdAt | date: 'medium'">{{ d.createdAt | ago }}</td>
                </tr>
              } @empty {
                <tr><td colspan="7"><app-empty icon="scroll-text" title="No deliveries" text="Deliveries appear here as soon as an endpoint receives an event." /></td></tr>
              }
            </tbody>
          </table>
        </div>
        <app-paginator [page]="page()" [size]="size()" [total]="total()" [sizes]="[20, 50, 100]"
                       (pageChange)="load($event)" (sizeChange)="size.set($event); load(0)" />
      </div>
    </div>

    <app-modal [title]="'Delivery #' + (detail()?.delivery?.id ?? '')" [open]="!!detail()" (closed)="detail.set(null)" [width]="760">
      @if (detail(); as t) {
        <div class="stack">
          <div class="row wrap" style="gap:8px">
            <span class="badge" [class]="'badge ' + tone(t.delivery.status)">{{ t.delivery.status }}</span>
            <strong>{{ t.delivery.eventType }}</strong><span class="muted small">→ {{ t.url }}</span>
            <span class="spacer"></span>
            <button class="btn btn-primary btn-sm" type="button" (click)="resend(t)" [disabled]="busy()"><app-icon name="send" [size]="15" /> Resend</button>
          </div>
          <div class="grid-2 small">
            <div class="kv"><span class="muted">Attempts</span><span>{{ t.delivery.attempts }}</span></div>
            <div class="kv"><span class="muted">Response</span><span>{{ t.delivery.responseStatus ? 'HTTP ' + t.delivery.responseStatus : '—' }} · {{ t.delivery.durationMs ?? '—' }} ms</span></div>
            <div class="kv"><span class="muted">Created</span><span>{{ t.delivery.createdAt | date: 'medium' }}</span></div>
            <div class="kv"><span class="muted">Delivered</span><span>{{ t.delivery.deliveredAt ? (t.delivery.deliveredAt | date: 'medium') : '—' }}</span></div>
          </div>
          @if (t.delivery.error) { <div class="error-box">{{ t.delivery.error }}</div> }
          <app-json-view label="Request headers" [value]="t.requestHeaders" [maxHeight]="160" />
          <app-json-view label="Payload" [value]="t.payload" [maxHeight]="300" />
          <app-json-view label="Response body" [value]="t.responseBody || '(empty)'" [maxHeight]="160" />
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .toolbar { padding: 14px 16px; gap: 10px; flex-wrap: wrap; border-bottom: 1px solid var(--border); }
    .toolbar .grow { flex: 1 1 220px; }
    .clickable { cursor: pointer; }
    .danger-text { color: var(--danger); }
    .error-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .88rem; }
  `],
})
export class DeliveriesPage {
  private api = inject(IntegrationApi);
  private toast = inject(ToastService);

  /** ?endpoint=3 pre-filters (from the endpoints list). */
  readonly endpoint = input<string>();

  protected readonly items = signal<WebhookDelivery[]>([]);
  protected readonly endpoints = signal<WebhookEndpoint[]>([]);
  protected readonly groups = signal<{ group: string; events: WebhookEventInfo[] }[]>([]);
  protected readonly endpointId = signal<number | null>(null);
  protected readonly event = signal('');
  protected readonly status = signal<DeliveryStatus | ''>('');
  protected readonly page = signal(0);
  protected readonly size = signal(20);
  protected readonly total = signal(0);
  protected readonly detail = signal<WebhookDeliveryDetail | null>(null);
  protected readonly busy = signal(false);
  protected readonly search$ = new Subject<string>();
  protected readonly tone = statusTone;
  private q = '';

  constructor() {
    this.api.endpoints().subscribe(e => this.endpoints.set(e));
    this.api.events().subscribe(e => this.groups.set(groupEvents(e)));
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.q = q; this.load(0); });
    effect(() => {
      const e = this.endpoint();
      untracked(() => { this.endpointId.set(e ? +e : null); this.load(0); });
    });
  }

  protected load(page: number) {
    this.api.deliveries({ endpointId: this.endpointId(), status: this.status(), event: this.event(), q: this.q, page, size: this.size() })
      .subscribe(p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); });
  }

  protected open(d: WebhookDelivery) { this.api.delivery(d.id).subscribe(t => this.detail.set(t)); }

  protected resend(t: WebhookDeliveryDetail) {
    this.busy.set(true);
    this.api.resend(t.delivery.id).subscribe({
      next: r => {
        this.busy.set(false);
        this.detail.set(r);
        this.toast[r.delivery.status === 'SUCCESS' ? 'success' : 'error'](r.delivery.status === 'SUCCESS' ? 'Delivered' : 'Delivery failed — will retry');
        this.load(0);
      },
      error: () => this.busy.set(false),
    });
  }
}
