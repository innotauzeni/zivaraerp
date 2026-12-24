import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DeliveryStats, OrgSummary, WebhookDeliveryDetail, WebhookEndpoint, WebhookEventInfo, WebhookSecret } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { IntegrationApi } from '../../data/integration.api';
import { OrganizationApi } from '../../data/organization.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI, eventLabel, groupEvents, statusTone } from './integration-ui';

/** Webhooks › Endpoints: URLs that receive signed JSON events (one event type or all). */
@Component({
  selector: 'app-webhooks-page',
  imports: [FormsModule, RouterLink, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Webhooks / Endpoints" title="Webhooks" subtitle="Configure endpoints that receive events from Zivara in real time.">
        <a class="btn btn-outline" routerLink="/integrations/deliveries"><app-icon name="scroll-text" [size]="16" /> Delivery logs</a>
        <button class="btn btn-primary" type="button" (click)="openNew()"><app-icon name="plus" [size]="16" /> Add endpoint</button>
      </app-page-header>

      <div class="stats">
        <app-stat-card icon="webhook" label="Endpoints" [value]="endpoints().length" [hint]="activeCount() + ' active'" />
        <app-stat-card icon="circle-check" label="Delivered (24h)" [value]="stats()?.success ?? 0" tone="var(--success)" />
        <app-stat-card icon="refresh-cw" label="Retrying" [value]="stats()?.retrying ?? 0" tone="var(--warning)" />
        <app-stat-card icon="circle-x" label="Failed (24h)" [value]="stats()?.failed ?? 0" tone="var(--danger)" />
      </div>

      <div class="card pad-0">
        <div class="row toolbar">
          <div class="input-group grow"><app-icon class="icon-left" name="search" [size]="16" />
            <input class="input" placeholder="Search by name or URL" [ngModel]="q()" (ngModelChange)="q.set($event)" /></div>
          <select class="select" style="width:240px" [ngModel]="eventFilter()" (ngModelChange)="eventFilter.set($event)" aria-label="Event">
            <option value="">All events</option>
            <option value="*">Subscribed to every event</option>
            @for (g of groups(); track g.group) {
              <optgroup [label]="g.group">@for (e of g.events; track e.name) { <option [value]="e.name">{{ e.name }}</option> }</optgroup>
            }
          </select>
        </div>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Name</th><th>Event</th><th>URL</th><th>Last delivery</th><th>Status</th><th class="right">Actions</th></tr></thead>
            <tbody>
              @for (w of filtered(); track w.id) {
                <tr>
                  <td><strong>{{ w.name }}</strong>@if (w.companyName) { <br /><span class="faint small"><app-icon name="building-2" [size]="12" /> {{ w.companyName }} only</span> }</td>
                  <td><span class="badge primary">{{ w.eventType === '*' ? 'All events' : w.eventType }}</span></td>
                  <td class="mono small url" [title]="w.url">{{ w.url }}</td>
                  <td class="small">@if (w.lastDeliveryAt) { <span class="badge" [class]="'badge ' + tone(w.lastStatus)">{{ w.lastStatus }}</span> {{ w.lastDeliveryAt | ago }} } @else { <span class="faint">never</span> }</td>
                  <td><span class="badge" [class.success]="w.active">{{ w.active ? 'ACTIVE' : 'PAUSED' }}</span></td>
                  <td class="right nowrap">
                    <button class="btn btn-ghost btn-icon btn-sm" type="button" title="Send test" (click)="test(w)" [disabled]="testing() === w.id"><app-icon name="send" [size]="16" /></button>
                    <a class="btn btn-ghost btn-icon btn-sm" title="Deliveries" [routerLink]="['/integrations/deliveries']" [queryParams]="{ endpoint: w.id }"><app-icon name="scroll-text" [size]="16" /></a>
                    <button class="btn btn-outline btn-icon btn-sm" type="button" title="Edit" (click)="openEdit(w)"><app-icon name="pencil" [size]="15" /></button>
                    <button class="btn btn-outline btn-icon btn-sm danger" type="button" title="Delete" (click)="remove(w)"><app-icon name="trash-2" [size]="15" /></button>
                  </td>
                </tr>
              } @empty {
                <tr><td colspan="6"><app-empty icon="webhook" title="No endpoints yet" text="Add an endpoint to send events (orders, enrollments, users…) to your ERP, CRM or school system.">
                  <button class="btn btn-primary" type="button" (click)="openNew()"><app-icon name="plus" [size]="16" /> Add endpoint</button></app-empty></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="card help">
        <h3><app-icon name="shield" [size]="18" /> Verifying requests</h3>
        <p class="muted small">Every request is a <code>POST</code> with a JSON body and these headers: <code>X-Zivara-Event</code>, <code>X-Zivara-Delivery</code>,
          <code>X-Zivara-Timestamp</code> and <code>X-Zivara-Signature: sha256=…</code> — an HMAC-SHA256 of <code>timestamp + "." + body</code> using the endpoint's secret.
          Reply with any 2xx status within 20 seconds; otherwise Zivara retries after 1 min, 5 min, 30 min, 2 h and 6 h.</p>
        <app-json-view label="Node.js example" [value]="verifySnippet" [maxHeight]="220" />
      </div>
    </div>

    <app-modal [title]="editing() ? 'Edit Webhook Endpoint' : 'Add Webhook Endpoint'" [open]="formOpen()" (closed)="formOpen.set(false)" [width]="680">
      @if (formOpen()) {
        @if (createdSecret(); as s) {
          <div class="stack">
            <app-empty icon="circle-check" title="Endpoint created" text="Copy the signing secret now and store it in the receiving system. You can reveal it again later from Edit." />
            <div class="field"><span class="label">Signing secret</span>
              <div class="row"><input class="input mono" readonly [value]="s.secret" /><button class="btn btn-outline" type="button" (click)="copy(s.secret)"><app-icon name="copy" [size]="15" /> Copy</button></div>
              <span class="hint">{{ s.howToVerify }}</span></div>
            <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="button" (click)="formOpen.set(false)">Done</button></div>
          </div>
        } @else {
          <form class="stack" (ngSubmit)="save()" #f="ngForm">
            <div class="field"><label for="wn">Name</label>
              <input id="wn" class="input" name="n" [(ngModel)]="form.name" required maxlength="150" placeholder="e.g. ERP Integration" /></div>
            <div class="field"><label for="wu">Endpoint URL</label>
              <input id="wu" class="input mono" name="u" [(ngModel)]="form.url" required maxlength="1000" placeholder="https://erp.example.com/webhooks/zivara" pattern="https?://.+" /></div>
            <div class="field"><label for="we">Event Type</label>
              <select id="we" class="select" name="e" [ngModel]="form.eventType" (ngModelChange)="form.eventType = $event; eventType.set($event)" required>
                <option value="*">All events (*)</option>
                @for (g of groups(); track g.group) {
                  <optgroup [label]="g.group">@for (e of g.events; track e.name) { @if (e.name !== 'Ping') { <option [value]="e.name">{{ e.name }}</option> } }</optgroup>
                }
              </select></div>
            @if (selectedEvent(); as ev) {
              <div class="event-box">
                <p class="muted">{{ ev.description }} Document type <strong>{{ ev.documentType }}</strong>.</p>
                <app-json-view [collapsible]="true" label="Payload structure (JSON)" [value]="ev.samplePayload" />
              </div>
            } @else {
              <div class="event-box"><p class="muted">Every event is sent to this URL. Use the <code>eventType</code> field (or the <code>X-Zivara-Event</code> header) to tell them apart.
                All payloads share the envelope <code>eventType, occurredAt, companyId, documentType, documentId, payloadVersion, document</code>.</p></div>
            }
            <div class="grid-2">
              <div class="field"><label for="wo">Organisation</label>
                <select id="wo" class="select" name="o" [(ngModel)]="form.companyId">
                  <option [ngValue]="null">All organisations & platform events</option>
                  @for (o of orgs(); track o.id) { <option [ngValue]="o.id">{{ o.name }}</option> }
                </select>
                <span class="hint">Limit to events whose companyId is this organisation.</span></div>
              <div class="field"><span class="label">Status</span>
                <label class="switch-row"><input type="checkbox" name="a" [(ngModel)]="form.active" /> Active — send events</label></div>
            </div>
            <div class="field"><label for="wd">Description <span class="faint">(optional)</span></label>
              <input id="wd" class="input" name="d" [(ngModel)]="form.description" maxlength="500" placeholder="What the receiving system does with these events" /></div>
            <div class="field"><span class="label">Custom headers <span class="faint">(optional)</span></span>
              <app-kv-editor [(value)]="form.customHeaders" valuePlaceholder="e.g. Bearer abc123" /></div>
            @if (editing(); as w) {
              <div class="field secret"><span class="label">Signing secret</span>
                <div class="row">
                  <input class="input mono" readonly [value]="revealed()?.secret ?? w.secretPreview" />
                  <button class="btn btn-outline btn-sm" type="button" (click)="reveal(w)"><app-icon name="eye" [size]="15" /> Reveal</button>
                  <button class="btn btn-outline btn-sm" type="button" (click)="rotate(w)"><app-icon name="refresh-cw" [size]="15" /> Rotate</button>
                </div></div>
            }
            <div class="row"><span class="spacer"></span>
              <button class="btn btn-ghost" type="button" (click)="formOpen.set(false)">Cancel</button>
              <button class="btn btn-primary" type="submit" [disabled]="f.invalid || busy()">{{ editing() ? 'Save changes' : 'Add endpoint' }}</button></div>
          </form>
        }
      }
    </app-modal>

    <app-modal title="Test delivery" [open]="!!testResult()" (closed)="testResult.set(null)" [width]="680">
      @if (testResult(); as t) {
        <div class="stack">
          <div class="row"><span class="badge" [class]="'badge ' + tone(t.delivery.status)">{{ t.delivery.status }}</span>
            <span class="muted small">{{ t.delivery.eventType }} → {{ t.url }}</span><span class="spacer"></span>
            <span class="small">{{ t.delivery.responseStatus ? 'HTTP ' + t.delivery.responseStatus : '' }} · {{ t.delivery.durationMs }} ms</span></div>
          @if (t.delivery.error) { <div class="error-box">{{ t.delivery.error }}@if (t.delivery.nextAttemptAt) { — will retry {{ t.delivery.nextAttemptAt | ago }} }</div> }
          <app-json-view label="Request body" [value]="t.payload" [maxHeight]="240" />
          <app-json-view label="Response" [value]="t.responseBody || '(empty)'" [maxHeight]="160" />
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .stats { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 14px; margin-bottom: 18px; }
    .toolbar { padding: 14px 16px; gap: 10px; flex-wrap: wrap; border-bottom: 1px solid var(--border); }
    .toolbar .grow { flex: 1 1 240px; }
    .url { max-width: 280px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .nowrap { white-space: nowrap; }
    .danger { color: var(--danger); border-color: color-mix(in srgb, var(--danger) 40%, transparent); }
    .event-box { padding: 14px; border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface-2); display: flex; flex-direction: column; gap: 10px; }
    .event-box p { margin: 0; line-height: 1.55; }
    .switch-row { display: flex; align-items: center; gap: 8px; height: 42px; }
    .secret .row { gap: 8px; } .secret .input { flex: 1; }
    .help { margin-top: 18px; display: flex; flex-direction: column; gap: 10px; }
    .help p { margin: 0; line-height: 1.6; }
    code { font-size: .8em; padding: 1px 5px; border-radius: 5px; background: var(--surface-3); }
    .error-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .88rem; }
  `],
})
export class WebhooksPage {
  private api = inject(IntegrationApi);
  private orgApi = inject(OrganizationApi);
  private toast = inject(ToastService);

  protected readonly endpoints = signal<WebhookEndpoint[]>([]);
  protected readonly events = signal<WebhookEventInfo[]>([]);
  protected readonly orgs = signal<OrgSummary[]>([]);
  protected readonly stats = signal<DeliveryStats | null>(null);
  protected readonly q = signal('');
  protected readonly eventFilter = signal('');
  protected readonly formOpen = signal(false);
  protected readonly editing = signal<WebhookEndpoint | null>(null);
  protected readonly createdSecret = signal<WebhookSecret | null>(null);
  protected readonly revealed = signal<WebhookSecret | null>(null);
  protected readonly testResult = signal<WebhookDeliveryDetail | null>(null);
  protected readonly testing = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly eventType = signal('*');
  protected form = this.blank();
  protected readonly tone = statusTone;
  protected readonly label = eventLabel;

  protected readonly groups = computed(() => groupEvents(this.events()));
  protected readonly activeCount = computed(() => this.endpoints().filter(e => e.active).length);
  protected readonly filtered = computed(() => {
    const q = this.q().toLowerCase().trim(), ev = this.eventFilter();
    return this.endpoints().filter(w => (!ev || w.eventType === ev) && (!q || w.name.toLowerCase().includes(q) || w.url.toLowerCase().includes(q)));
  });
  protected readonly selectedEvent = computed(() => this.events().find(e => e.name === this.eventType()) ?? null);

  protected readonly verifySnippet = `// Express: app.post('/webhooks/zivara', express.raw({ type: 'application/json' }), handler)
const crypto = require('crypto');
function handler(req, res) {
  const ts = req.header('X-Zivara-Timestamp');
  const expected = 'sha256=' + crypto.createHmac('sha256', process.env.ZIVARA_SECRET)
    .update(ts + '.' + req.body.toString('utf8')).digest('hex');
  if (expected !== req.header('X-Zivara-Signature')) return res.status(401).end();
  const event = JSON.parse(req.body);   // { eventType, occurredAt, companyId, documentType, documentId, payloadVersion, document }
  res.status(200).end();                // respond fast, process async
}`;

  constructor() {
    this.load();
    this.api.events().subscribe(e => this.events.set(e));
    this.orgApi.all().subscribe({ next: o => this.orgs.set(o), error: () => {} });
  }

  private load() {
    this.api.endpoints().subscribe(e => this.endpoints.set(e));
    this.api.deliveryStats().subscribe({ next: s => this.stats.set(s), error: () => {} });
  }

  private blank() {
    return { name: '', url: '', eventType: '*', companyId: null as number | null, description: '', customHeaders: {} as Record<string, string>, active: true };
  }

  protected openNew() {
    this.editing.set(null);
    this.createdSecret.set(null);
    this.revealed.set(null);
    this.form = this.blank();
    this.bindEvent();
    this.formOpen.set(true);
  }

  protected openEdit(w: WebhookEndpoint) {
    this.editing.set(w);
    this.createdSecret.set(null);
    this.revealed.set(null);
    this.form = { name: w.name, url: w.url, eventType: w.eventType, companyId: w.companyId, description: w.description ?? '',
      customHeaders: { ...w.customHeaders }, active: w.active };
    this.bindEvent();
    this.formOpen.set(true);
  }

  private bindEvent() {
    this.eventType.set(this.form.eventType);
  }

  protected save() {
    this.busy.set(true);
    const body = { ...this.form, description: this.form.description || null };
    const e = this.editing();
    if (e) {
      this.api.updateEndpoint(e.id, body).subscribe({
        next: () => { this.busy.set(false); this.formOpen.set(false); this.toast.success('Endpoint saved'); this.load(); },
        error: () => this.busy.set(false),
      });
    } else {
      this.api.createEndpoint(body).subscribe({
        next: s => { this.busy.set(false); this.createdSecret.set(s); this.load(); },
        error: () => this.busy.set(false),
      });
    }
  }

  protected reveal(w: WebhookEndpoint) { this.api.secret(w.id).subscribe(s => this.revealed.set(s)); }

  protected rotate(w: WebhookEndpoint) {
    if (!confirm('Rotate the secret? The receiving system must be updated with the new secret.')) return;
    this.api.rotateSecret(w.id).subscribe(s => { this.revealed.set(s); this.toast.success('New secret generated'); });
  }

  protected test(w: WebhookEndpoint) {
    this.testing.set(w.id);
    this.api.testEndpoint(w.id).subscribe({
      next: r => { this.testing.set(null); this.testResult.set(r); this.load(); },
      error: () => this.testing.set(null),
    });
  }

  protected remove(w: WebhookEndpoint) {
    if (!confirm(`Delete “${w.name}” and its delivery history?`)) return;
    this.api.deleteEndpoint(w.id).subscribe(() => { this.toast.success('Endpoint deleted'); this.load(); });
  }

  protected copy(text: string) { navigator.clipboard?.writeText(text).then(() => this.toast.success('Copied')); }
}
