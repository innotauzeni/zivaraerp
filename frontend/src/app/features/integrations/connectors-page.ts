import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthType, CallResult, Connection, Flow, FlowRunDetail } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { IntegrationApi } from '../../data/integration.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI, eventLabel, statusTone } from './integration-ui';

const AUTH: { id: AuthType; title: string; text: string }[] = [
  { id: 'NONE', title: 'No sign-in', text: 'The other system is open, or protected another way (e.g. VPN).' },
  { id: 'API_KEY_HEADER', title: 'API key (header)', text: 'Most common. The key is sent in a header such as X-API-Key.' },
  { id: 'BEARER', title: 'Bearer token', text: 'Sent as "Authorization: Bearer <token>".' },
  { id: 'BASIC', title: 'Username & password', text: 'HTTP Basic authentication.' },
  { id: 'API_KEY_QUERY', title: 'API key (in the URL)', text: 'Added to the address, e.g. ?api_key=…' },
];

/** No-code connectors: saved connections and the flows that use them. */
@Component({
  selector: 'app-connectors-page',
  imports: [FormsModule, RouterLink, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Integrations" title="Connectors" subtitle="Connect Zivara to any system that has a web address (API) — no developer needed.">
        <button class="btn btn-outline" type="button" (click)="openConnection()"><app-icon name="plug" [size]="16" /> New connection</button>
        <a class="btn btn-primary" routerLink="/integrations/connectors/flows/new"><app-icon name="plus" [size]="16" /> New flow</a>
      </app-page-header>

      <div class="how">
        <div class="step"><span class="n">1</span><div><strong>Add a connection</strong><p>Paste the other system's address and its key. Saved once, used by many flows.</p></div></div>
        <div class="step"><span class="n">2</span><div><strong>Create a flow</strong><p><b>Send</b> data when something happens here, or <b>fetch</b> data from there on a schedule.</p></div></div>
        <div class="step"><span class="n">3</span><div><strong>Match the fields</strong><p>Pick which field goes where. Auto-map does most of it; the preview shows the result.</p></div></div>
        <div class="step"><span class="n">4</span><div><strong>Test & switch on</strong><p>Send a test, check the run history, done.</p></div></div>
      </div>

      <div class="tabs" style="margin-bottom:14px">
        <button class="tab" [class.active]="tab() === 'flows'" (click)="tab.set('flows')"><app-icon name="workflow" [size]="16" /> Flows ({{ flows().length }})</button>
        <button class="tab" [class.active]="tab() === 'connections'" (click)="tab.set('connections')"><app-icon name="plug" [size]="16" /> Connections ({{ connections().length }})</button>
      </div>

      @if (tab() === 'flows') {
        <div class="flows">
          @for (f of flows(); track f.id) {
            <div class="card flow" [class.off]="!f.active">
              <div class="row">
                <span class="dir" [class.pull]="f.direction === 'PULL'"><app-icon [name]="f.direction === 'PUSH' ? 'arrow-up-right' : 'arrow-down-left'" [size]="18" /></span>
                <div class="stack-sm" style="gap:2px;flex:1;min-width:0">
                  <strong class="truncate">{{ f.name }}</strong>
                  <span class="muted small truncate">{{ f.direction === 'PUSH' ? 'Send to' : 'Fetch from' }} {{ f.connectionName }} · {{ f.httpMethod }} {{ f.path || '/' }}</span>
                </div>
                <label class="toggle" [title]="f.active ? 'On' : 'Off'"><input type="checkbox" [checked]="f.active" (change)="toggle(f)" /><span></span></label>
              </div>
              <div class="row wrap meta">
                @if (f.direction === 'PUSH') { <span class="badge primary"><app-icon name="zap" [size]="12" /> When: {{ label(f.eventType) }}</span> }
                @else {
                  <span class="badge info"><app-icon name="clock" [size]="12" /> {{ f.scheduleMinutes ? 'Every ' + every(f.scheduleMinutes) : 'Manual only' }}</span>
                  <span class="badge">→ {{ f.targetEntity }}</span>
                }
                <span class="badge">{{ f.mapping.length }} field{{ f.mapping.length === 1 ? '' : 's' }} mapped</span>
                @if (f.lastStatus) { <span class="badge" [class]="'badge ' + tone(f.lastStatus)">{{ f.lastStatus }} {{ f.lastRunAt | ago }}</span> }
              </div>
              <div class="row acts">
                <a class="btn btn-outline btn-sm" [routerLink]="['/integrations/connectors/flows', f.id]"><app-icon name="pencil" [size]="14" /> Edit</a>
                <button class="btn btn-outline btn-sm" type="button" (click)="test(f)" [disabled]="busy() === f.id">
                  <app-icon [name]="f.direction === 'PUSH' ? 'send' : 'eye'" [size]="14" /> {{ f.direction === 'PUSH' ? 'Send test' : 'Dry run' }}</button>
                @if (f.direction === 'PULL') { <button class="btn btn-outline btn-sm" type="button" (click)="run(f)" [disabled]="busy() === f.id"><app-icon name="play" [size]="14" /> Run now</button> }
                <a class="btn btn-ghost btn-sm" [routerLink]="['/integrations/runs']" [queryParams]="{ flow: f.id }"><app-icon name="history" [size]="14" /> History</a>
                <span class="spacer"></span>
                <button class="btn btn-ghost btn-icon btn-sm danger" type="button" (click)="deleteFlow(f)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button>
              </div>
            </div>
          } @empty {
            <div class="card full"><app-empty icon="workflow" title="No flows yet"
              [text]="connections().length ? 'Create a flow to send or fetch data.' : 'Start by adding a connection to the other system.'">
              @if (connections().length) { <a class="btn btn-primary" routerLink="/integrations/connectors/flows/new">New flow</a> }
              @else { <button class="btn btn-primary" type="button" (click)="openConnection()">New connection</button> }
            </app-empty></div>
          }
        </div>
      } @else {
        <div class="card pad-0">
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>Name</th><th>Address</th><th>Sign-in</th><th>Flows</th><th>Status</th><th class="right">Actions</th></tr></thead>
              <tbody>
                @for (c of connections(); track c.id) {
                  <tr>
                    <td><strong>{{ c.name }}</strong></td>
                    <td class="mono small">{{ c.baseUrl }}</td>
                    <td class="small">{{ authTitle(c.authType) }}@if (c.secretPreview) { <span class="faint"> {{ c.secretPreview }}</span> }</td>
                    <td>{{ c.flowCount }}</td>
                    <td><span class="badge" [class.success]="c.active">{{ c.active ? 'ACTIVE' : 'PAUSED' }}</span></td>
                    <td class="right nowrap">
                      <button class="btn btn-ghost btn-sm" type="button" (click)="testConn(c)"><app-icon name="activity" [size]="15" /> Test</button>
                      <button class="btn btn-outline btn-icon btn-sm" type="button" (click)="openConnection(c)" aria-label="Edit"><app-icon name="pencil" [size]="15" /></button>
                      <button class="btn btn-outline btn-icon btn-sm danger" type="button" (click)="deleteConnection(c)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button>
                    </td>
                  </tr>
                } @empty { <tr><td colspan="6"><app-empty icon="plug" title="No connections yet" text="A connection stores where the other system is and how to sign in." /></td></tr> }
              </tbody>
            </table>
          </div>
        </div>
      }
    </div>

    <app-modal [title]="editingConn() ? 'Edit connection' : 'New connection'" [open]="connOpen()" (closed)="connOpen.set(false)" [width]="640">
      @if (connOpen()) {
        <form class="stack" (ngSubmit)="saveConnection()" #f="ngForm">
          <div class="field"><label for="cn">Name</label>
            <input id="cn" class="input" name="n" [(ngModel)]="conn.name" required maxlength="150" placeholder="e.g. School management system" /></div>
          <div class="field"><label for="cu">Base address (URL)</label>
            <input id="cu" class="input mono" name="u" [(ngModel)]="conn.baseUrl" required pattern="https?://.+" placeholder="https://api.example.com/v1" />
            <span class="hint">The part every request starts with. Flows add the rest, e.g. <code>/students</code>.</span></div>
          <div class="field"><span class="label">How does it sign in?</span>
            <div class="auth-grid">
              @for (a of auth; track a.id) {
                <button type="button" class="auth" [class.on]="conn.authType === a.id" (click)="conn.authType = a.id"><strong>{{ a.title }}</strong><span>{{ a.text }}</span></button>
              }
            </div></div>
          @if (conn.authType === 'API_KEY_HEADER' || conn.authType === 'API_KEY_QUERY') {
            <div class="field"><label for="ck">{{ conn.authType === 'API_KEY_HEADER' ? 'Header name' : 'Parameter name' }}</label>
              <input id="ck" class="input" name="k" [(ngModel)]="conn.authKeyName" [placeholder]="conn.authType === 'API_KEY_HEADER' ? 'X-API-Key' : 'api_key'" /></div>
          }
          @if (conn.authType === 'BASIC') {
            <div class="field"><label for="cus">Username</label><input id="cus" class="input" name="us" [(ngModel)]="conn.authUsername" autocomplete="off" /></div>
          }
          @if (conn.authType !== 'NONE') {
            <div class="field"><label for="cs">{{ conn.authType === 'BASIC' ? 'Password' : conn.authType === 'BEARER' ? 'Token' : 'API key' }}</label>
              <input id="cs" class="input mono" type="password" name="s" [(ngModel)]="conn.authSecret" autocomplete="new-password"
                     [placeholder]="editingConn()?.secretPreview ? 'Saved (' + editingConn()!.secretPreview + ') — leave empty to keep' : 'Paste it here'" />
              <span class="hint">Stored encrypted. Never shown again in full.</span></div>
          }
          <div class="field"><span class="label">Extra headers <span class="faint">(optional)</span></span>
            <app-kv-editor [(value)]="conn.defaultHeaders" /></div>
          <label class="row" style="gap:8px"><input type="checkbox" name="a" [(ngModel)]="conn.active" /> Active</label>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="connOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="submit" [disabled]="f.invalid || saving()">Save connection</button></div>
        </form>
      }
    </app-modal>

    <app-modal title="Connection test" [open]="!!connTest()" (closed)="connTest.set(null)" [width]="640">
      @if (connTest(); as t) {
        <div class="stack">
          <div class="row" style="gap:8px">
            <span class="badge" [class.success]="t.result.ok" [class.danger]="!t.result.ok">{{ t.result.ok ? 'Connected' : 'Failed' }}</span>
            <span class="muted small mono">GET {{ t.result.url }}</span><span class="spacer"></span>
            <span class="small">{{ t.result.status ? 'HTTP ' + t.result.status : '' }} · {{ t.result.durationMs }} ms</span></div>
          @if (t.result.error) { <div class="error-box">{{ t.result.error }}</div> }
          <div class="row" style="gap:8px"><input class="input mono" [(ngModel)]="testPath" placeholder="/health or /students?limit=1" />
            <button class="btn btn-outline" type="button" (click)="testConn(t.conn)">Try path</button></div>
          <app-json-view label="Response" [value]="t.result.json ?? t.result.body ?? '(empty)'" [maxHeight]="260" />
        </div>
      }
    </app-modal>

    <app-modal [title]="lastRun()?.run?.trigger === 'TEST' ? 'Test result' : 'Run result'" [open]="!!lastRun()" (closed)="lastRun.set(null)" [width]="720">
      @if (lastRun(); as d) {
        <div class="stack">
          <div class="row wrap" style="gap:8px"><span class="badge" [class]="'badge ' + tone(d.run.status)">{{ d.run.status }}</span>
            <span class="small mono">{{ d.run.requestMethod }} {{ d.run.requestUrl }}</span><span class="spacer"></span>
            <span class="small">{{ d.run.responseStatus ? 'HTTP ' + d.run.responseStatus : '' }} · {{ d.run.recordsOk }}/{{ d.run.recordsTotal }} ok</span></div>
          @if (d.run.error) { <div class="error-box">{{ d.run.error }}</div> }
          @if (d.preview.length) { <app-json-view [label]="'Mapped records (dry run, first ' + d.preview.length + ')'" [value]="d.preview" [maxHeight]="300" /> }
          @if (d.requestBody && !d.preview.length) { <app-json-view label="Sent" [value]="d.requestBody" [maxHeight]="240" /> }
          <app-json-view label="Response" [value]="d.responseBody || '(empty)'" [maxHeight]="200" />
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .how { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 12px; margin-bottom: 18px; }
    .step { display: flex; gap: 12px; padding: 14px; border-radius: var(--radius); background: var(--surface); border: 1px solid var(--border); }
    .step p { margin: 4px 0 0; font-size: .84rem; color: var(--text-muted); line-height: 1.45; }
    .n { flex: none; width: 28px; height: 28px; border-radius: 50%; display: grid; place-items: center; background: var(--hero); color: #fff; font-weight: 700; font-size: .85rem; }
    .flows { display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 14px; }
    .flow { display: flex; flex-direction: column; gap: 12px; }
    .flow.off { opacity: .65; }
    .dir { width: 38px; height: 38px; border-radius: 11px; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); flex: none; }
    .dir.pull { background: var(--info-soft); color: var(--accent); }
    .meta { gap: 6px; }
    .acts { gap: 6px; flex-wrap: wrap; }
    .full { grid-column: 1 / -1; }
    .nowrap { white-space: nowrap; }
    .danger { color: var(--danger); }
    .auth-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 8px; }
    .auth { text-align: left; display: flex; flex-direction: column; gap: 3px; padding: 10px 12px; border-radius: var(--radius-sm); border: 1px solid var(--border);
      background: var(--surface); color: var(--text); cursor: pointer; }
    .auth span { font-size: .78rem; color: var(--text-muted); line-height: 1.35; }
    .auth.on { border-color: var(--primary); background: var(--primary-soft); box-shadow: 0 0 0 1px var(--primary); }
    .toggle { position: relative; width: 40px; height: 22px; flex: none; cursor: pointer; }
    .toggle input { opacity: 0; width: 0; height: 0; }
    .toggle span { position: absolute; inset: 0; border-radius: 999px; background: var(--surface-3); transition: .2s; }
    .toggle span::after { content: ''; position: absolute; top: 3px; left: 3px; width: 16px; height: 16px; border-radius: 50%; background: #fff; transition: .2s; box-shadow: 0 1px 3px rgba(0,0,0,.3); }
    .toggle input:checked + span { background: var(--success); }
    .toggle input:checked + span::after { transform: translateX(18px); }
    code { font-size: .8em; padding: 1px 5px; border-radius: 5px; background: var(--surface-3); }
    .error-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .88rem; white-space: pre-line; }
  `],
})
export class ConnectorsPage {
  private api = inject(IntegrationApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  protected readonly auth = AUTH;
  protected readonly tab = signal<'flows' | 'connections'>('flows');
  protected readonly flows = signal<Flow[]>([]);
  protected readonly connections = signal<Connection[]>([]);
  protected readonly connOpen = signal(false);
  protected readonly editingConn = signal<Connection | null>(null);
  protected readonly connTest = signal<{ conn: Connection; result: CallResult } | null>(null);
  protected readonly lastRun = signal<FlowRunDetail | null>(null);
  protected readonly busy = signal<number | null>(null);
  protected readonly saving = signal(false);
  protected readonly tone = statusTone;
  protected readonly label = eventLabel;
  protected testPath = '';
  protected conn = this.blankConn();
  protected readonly hasConnections = computed(() => this.connections().length > 0);

  constructor() { this.load(); }

  private load() {
    this.api.flows().subscribe(f => this.flows.set(f));
    this.api.connections().subscribe(c => this.connections.set(c));
  }

  private blankConn() {
    return { name: '', baseUrl: '', authType: 'API_KEY_HEADER' as AuthType, authKeyName: '', authUsername: '', authSecret: '',
      defaultHeaders: {} as Record<string, string>, active: true };
  }

  protected authTitle(a: AuthType) { return AUTH.find(x => x.id === a)?.title ?? a; }
  protected every(m: number) { return m % 1440 === 0 ? (m / 1440) + ' day(s)' : m % 60 === 0 ? (m / 60) + ' hour(s)' : m + ' min'; }

  protected openConnection(c?: Connection) {
    this.editingConn.set(c ?? null);
    this.conn = c ? { name: c.name, baseUrl: c.baseUrl, authType: c.authType, authKeyName: c.authKeyName ?? '', authUsername: c.authUsername ?? '',
      authSecret: '', defaultHeaders: { ...c.defaultHeaders }, active: c.active } : this.blankConn();
    this.connOpen.set(true);
  }

  protected saveConnection() {
    this.saving.set(true);
    const e = this.editingConn();
    const body = { ...this.conn, authKeyName: this.conn.authKeyName || null, authUsername: this.conn.authUsername || null,
      authSecret: this.conn.authType === 'NONE' ? '' : (this.conn.authSecret || (e ? null : '')) };
    this.api.saveConnection(body, e?.id).subscribe({
      next: c => {
        this.saving.set(false);
        this.connOpen.set(false);
        this.toast.success('Connection saved');
        this.load();
        if (!e) this.testConn(c);
      },
      error: () => this.saving.set(false),
    });
  }

  protected testConn(c: Connection) {
    this.api.testConnection(c.id, this.testPath || undefined).subscribe(result => this.connTest.set({ conn: c, result }));
  }

  protected deleteConnection(c: Connection) {
    if (!confirm(`Delete “${c.name}”${c.flowCount ? ' and its ' + c.flowCount + ' flow(s)' : ''}?`)) return;
    this.api.deleteConnection(c.id).subscribe(() => { this.toast.success('Connection deleted'); this.load(); });
  }

  protected toggle(f: Flow) {
    this.api.saveFlow({ connectionId: f.connectionId, name: f.name, direction: f.direction, eventType: f.eventType, httpMethod: f.httpMethod, path: f.path,
      bodyMode: f.bodyMode, mapping: f.mapping, filterField: f.filterField, filterValue: f.filterValue, recordsPath: f.recordsPath,
      targetEntity: f.targetEntity, scheduleMinutes: f.scheduleMinutes, sampleJson: null, active: !f.active }, f.id)
      .subscribe(() => { this.toast.success(f.active ? 'Flow switched off' : 'Flow switched on'); this.load(); });
  }

  protected test(f: Flow) {
    this.busy.set(f.id);
    this.api.testFlow(f.id).subscribe({ next: d => { this.busy.set(null); this.lastRun.set(d); this.load(); }, error: () => this.busy.set(null) });
  }

  protected run(f: Flow) {
    if (!confirm(`Run “${f.name}” now? Records will be created or updated.`)) return;
    this.busy.set(f.id);
    this.api.runFlow(f.id).subscribe({ next: d => { this.busy.set(null); this.lastRun.set(d); this.load(); }, error: () => this.busy.set(null) });
  }

  protected deleteFlow(f: Flow) {
    if (!confirm(`Delete flow “${f.name}”?`)) return;
    this.api.deleteFlow(f.id).subscribe(() => { this.toast.success('Flow deleted'); this.load(); });
  }
}
