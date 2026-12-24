import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime } from 'rxjs';
import {
  BodyMode, Connection, ConnectorMetadata, FlowDirection, FlowPreview, FlowRunDetail, MappingRule, SampleResult, SourceType, WebhookEventInfo,
} from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { IntegrationApi } from '../../data/integration.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI, eventLabel, groupEvents, statusTone } from './integration-ui';

const SCHEDULES = [
  { v: 0, l: 'Only when I click “Run now”' }, { v: 15, l: 'Every 15 minutes' }, { v: 30, l: 'Every 30 minutes' }, { v: 60, l: 'Every hour' },
  { v: 360, l: 'Every 6 hours' }, { v: 1440, l: 'Once a day' },
];
const BODY_MODES: { id: BodyMode; title: string; text: string }[] = [
  { id: 'MAPPED', title: 'Choose the fields', text: 'Recommended. Send only what the other system expects, with its field names.' },
  { id: 'ENVELOPE', title: 'Send everything', text: 'The full event: eventType, occurredAt, companyId, documentType, documentId, payloadVersion, document.' },
  { id: 'DOCUMENT', title: 'Send only the record', text: 'Just the "document" part (the order, user, course…).' },
  { id: 'NONE', title: 'No body', text: 'Only call the address (useful with placeholders in the path).' },
];
const TRANSFORMS: Record<string, string> = {
  NONE: 'As is', TRIM: 'Trim spaces', UPPER: 'UPPERCASE', LOWER: 'lowercase', NUMBER: 'Number', STRING: 'Text', BOOLEAN: 'Yes/No (true/false)',
  DATE: 'Date (yyyy-mm-dd)', DATETIME: 'Date & time', FIRST_WORD: 'First word', LAST_WORDS: 'All but first word', SAFE_EMAIL: 'Safe email (clean up)',
};

/** Step-by-step flow designer: basics → trigger/source → field mapping with live preview → test & save. */
@Component({
  selector: 'app-flow-editor-page',
  imports: [FormsModule, RouterLink, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Connectors" [title]="flowId() ? 'Edit flow' : 'New flow'" [subtitle]="f.name || 'Send or fetch data without writing code'">
        <a class="btn btn-ghost" routerLink="/integrations/connectors"><app-icon name="arrow-left" [size]="16" /> Back to connectors</a>
      </app-page-header>

      <ol class="stepper">
        @for (s of steps; track s.n) {
          <li [class.on]="step() === s.n" [class.done]="step() > s.n">
            <button type="button" (click)="go(s.n)" [disabled]="s.n > maxStep()"><span class="n">@if (step() > s.n) { ✓ } @else { {{ s.n }} }</span>{{ s.label }}</button>
          </li>
        }
      </ol>

      <!-- STEP 1 -->
      @if (step() === 1) {
        <div class="card stack">
          <div class="field"><label for="fn">Give this flow a name</label>
            <input id="fn" class="input" [(ngModel)]="f.name" (ngModelChange)="touch()" maxlength="150" placeholder="e.g. Send paid orders to accounting" /></div>
          <div class="field"><label for="fc">Which system?</label>
            @if (connections().length) {
              <select id="fc" class="select" [(ngModel)]="f.connectionId" (ngModelChange)="touch()">
                <option [ngValue]="null" disabled>Choose a connection</option>
                @for (c of connections(); track c.id) { <option [ngValue]="c.id">{{ c.name }} — {{ c.baseUrl }}</option> }
              </select>
            } @else { <div class="note">No connections yet. <a routerLink="/integrations/connectors">Add one first</a> (address + key of the other system).</div> }
          </div>
          <div class="field"><span class="label">What should happen?</span>
            <div class="choice-grid two">
              <button type="button" class="choice" [class.on]="f.direction === 'PUSH'" (click)="setDirection('PUSH')">
                <app-icon name="arrow-up-right" [size]="22" /><strong>Send data out</strong><span>When something happens in Zivara (a payment, a new student, a certificate…), send it to the other system.</span></button>
              <button type="button" class="choice" [class.on]="f.direction === 'PULL'" (click)="setDirection('PULL')">
                <app-icon name="arrow-down-left" [size]="22" /><strong>Bring data in</strong><span>Regularly fetch records from the other system and create users, categories, enrollments or organisation members here.</span></button>
            </div></div>
          <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="button" [disabled]="!valid1()" (click)="go(2)">Next <app-icon name="chevron-right" [size]="16" /></button></div>
        </div>
      }

      <!-- STEP 2 -->
      @if (step() === 2) {
        @if (f.direction === 'PUSH') {
          <div class="card stack">
            <div class="field"><label for="fe">When this happens…</label>
              <select id="fe" class="select" [ngModel]="f.eventType" (ngModelChange)="f.eventType = $event; touch(true)">
                <option [ngValue]="null" disabled>Choose an event</option>
                @for (g of groups(); track g.group) {
                  <optgroup [label]="g.group">@for (e of g.events; track e.name) { @if (e.name !== 'Ping') { <option [value]="e.name">{{ label(e.name) }} ({{ e.name }})</option> } }</optgroup>
                }
              </select></div>
            @if (event(); as ev) {
              <div class="note"><strong>{{ label(ev.name) }}:</strong> {{ ev.description }}
                <app-json-view [collapsible]="true" label="See the data that comes with it" [value]="ev.samplePayload" /></div>
            }
            <div class="grid-2">
              <div class="field"><label for="fm">…call the other system with</label>
                <select id="fm" class="select" [(ngModel)]="f.httpMethod" (ngModelChange)="touch()">
                  @for (m of ['POST', 'PUT', 'PATCH', 'GET', 'DELETE']; track m) { <option [value]="m">{{ m }}{{ m === 'POST' ? ' (create)' : m === 'PUT' || m === 'PATCH' ? ' (update)' : '' }}</option> }
                </select></div>
              <div class="field"><label for="fp">at this path</label>
                <input id="fp" class="input mono" [(ngModel)]="f.path" (ngModelChange)="touch(true)" placeholder="/orders or /students/{{ '{{' }}document.userId}}" />
                <span class="hint">Added to {{ connection()?.baseUrl || 'the base address' }}. Put a field in double braces to insert it.</span></div>
            </div>
            <div class="field"><span class="label">What to send</span>
              <div class="choice-grid">
                @for (b of bodyModes; track b.id) {
                  <button type="button" class="choice small" [class.on]="f.bodyMode === b.id" (click)="f.bodyMode = b.id; touch(true)"><strong>{{ b.title }}</strong><span>{{ b.text }}</span></button>
                }
              </div></div>
            <details class="adv" [open]="!!f.filterField">
              <summary>Only send some of them (optional filter)</summary>
              <div class="grid-2" style="margin-top:10px">
                <div class="field"><label for="ff">Only when field</label>
                  <select id="ff" class="select" [(ngModel)]="f.filterField" (ngModelChange)="touch()">
                    <option [ngValue]="null">— always send —</option>
                    @for (p of sourcePaths(); track p.path) { <option [value]="p.path">{{ p.path }}</option> }
                  </select></div>
                <div class="field"><label for="fv">equals</label>
                  <input id="fv" class="input" [(ngModel)]="f.filterValue" (ngModelChange)="touch()" [disabled]="!f.filterField" placeholder="e.g. SUBSCRIPTION" /></div>
              </div>
            </details>
            <div class="row"><button class="btn btn-ghost" type="button" (click)="go(1)">Back</button><span class="spacer"></span>
              <button class="btn btn-primary" type="button" [disabled]="!valid2()" (click)="go(f.bodyMode === 'MAPPED' ? 3 : 4)">Next <app-icon name="chevron-right" [size]="16" /></button></div>
          </div>
        } @else {
          <div class="card stack">
            <div class="grid-2">
              <div class="field"><label for="pm">Fetch with</label>
                <select id="pm" class="select" [(ngModel)]="f.httpMethod" (ngModelChange)="touch()"><option value="GET">GET (read)</option><option value="POST">POST (search)</option></select></div>
              <div class="field"><label for="pp">from this path</label>
                <input id="pp" class="input mono" [(ngModel)]="f.path" (ngModelChange)="touch()" placeholder="/students?status=active" /></div>
            </div>
            <div class="row"><button class="btn btn-outline" type="button" (click)="fetchSample()" [disabled]="fetching()"><app-icon name="download" [size]="16" /> {{ fetching() ? 'Fetching…' : 'Fetch a sample now' }}</button>
              <span class="muted small">We call {{ connection()?.baseUrl }}{{ f.path || '' }} once so you can see the data.</span></div>
            @if (sampleResult(); as s) {
              <div class="note" [class.bad]="!s.call.ok">
                <div class="row wrap" style="gap:8px"><span class="badge" [class.success]="s.call.ok" [class.danger]="!s.call.ok">{{ s.call.ok ? 'HTTP ' + s.call.status : 'Failed' }}</span>
                  <span class="small">{{ s.call.error || (s.recordCount + ' record(s) found' + (f.recordsPath ? ' at “' + f.recordsPath + '”' : '')) }}</span></div>
                @if (s.call.arrayPaths.length) {
                  <div class="field" style="margin-top:10px"><span class="label">Where is the list of records?</span>
                    <div class="row wrap" style="gap:6px">
                      @for (p of s.call.arrayPaths; track p) { <button type="button" class="chip" [class.active]="(f.recordsPath || '$') === p" (click)="f.recordsPath = p === '$' ? null : p; fetchSample()">{{ p === '$' ? 'The whole response' : p }}</button> }
                    </div></div>
                }
              </div>
              @if (s.firstRecord) { <app-json-view label="First record" [value]="s.firstRecord" [maxHeight]="220" /> }
              @else if (s.call.ok) {
                <div class="note">No records at <strong>{{ f.recordsPath || 'the top of the response' }}</strong>. Look at the response below and click the list that holds your records above (names are case-sensitive, e.g. <code>Data</code>).</div>
                <app-json-view label="What came back" [value]="s.call.json ?? s.call.body" [maxHeight]="260" />
              }
            } @else if (pullSample()) {
              <app-json-view label="Saved sample record" [value]="pullSample()" [maxHeight]="200" [collapsible]="true" />
            }
            <div class="field"><label for="rp">Records path <span class="faint">(advanced)</span></label>
              <input id="rp" class="input mono" [(ngModel)]="f.recordsPath" (ngModelChange)="touch()" placeholder="data.items — leave empty if the response is the list" /></div>
            <div class="field"><span class="label">Each record becomes</span>
              <div class="choice-grid">
                @for (t of meta()?.targets ?? []; track t.name) {
                  <button type="button" class="choice small" [class.on]="f.targetEntity === t.name" (click)="setTarget(t.name)"><strong>{{ t.label }}</strong>
                    <span>{{ fieldNames(t.fields) }}</span></button>
                }
              </div></div>
            <div class="field"><label for="ps">How often?</label>
              <select id="ps" class="select" [(ngModel)]="f.scheduleMinutes" (ngModelChange)="touch()">
                @for (s of schedules; track s.v) { <option [ngValue]="s.v">{{ s.l }}</option> }
              </select></div>
            <div class="row"><button class="btn btn-ghost" type="button" (click)="go(1)">Back</button><span class="spacer"></span>
              <button class="btn btn-primary" type="button" [disabled]="!valid2()" (click)="go(3)">Next <app-icon name="chevron-right" [size]="16" /></button></div>
          </div>
        }
      }

      <!-- STEP 3 -->
      @if (step() === 3) {
        <div class="map-layout">
          <div class="card pad-0">
            <div class="row map-head">
              <div><strong>Match the fields</strong><div class="muted small">{{ f.direction === 'PUSH' ? 'Left: the name the other system expects. Right: where the value comes from in Zivara.' : 'Left: the Zivara field. Right: where the value comes from in each fetched record.' }}</div></div>
              <span class="spacer"></span>
              <button class="btn btn-outline btn-sm" type="button" (click)="autoMap()"><app-icon name="sparkles" [size]="15" /> Auto-map</button>
              @if (f.direction === 'PUSH') { <button class="btn btn-ghost btn-sm" type="button" (click)="addAllDocumentFields()">Add all record fields</button> }
            </div>
            <div class="rules">
              <div class="rule head"><span>{{ f.direction === 'PUSH' ? 'Send as' : 'Zivara field' }}</span><span>Value from</span><span>Change it</span><span></span></div>
              @for (r of mapping(); track $index; let i = $index) {
                <div class="rule">
                  <div>
                    @if (f.direction === 'PULL') {
                      <div class="tgt"><strong>{{ targetLabel(r.target) }}</strong>@if (isRequired(r.target)) { <span class="req">required</span> }</div>
                      <span class="faint small mono">{{ r.target }}</span>
                    } @else {
                      <input class="input mono" [ngModel]="r.target" (ngModelChange)="patch(i, { target: $event })" placeholder="e.g. customer.email" />
                    }
                  </div>
                  <div class="src">
                    <select class="select st" [ngModel]="r.sourceType" (ngModelChange)="patch(i, { sourceType: $event, source: '' })" aria-label="Source type">
                      <option value="FIELD">Field</option><option value="CONSTANT">Fixed value</option><option value="TEMPLATE">Text with fields</option>
                    </select>
                    @if (r.sourceType === 'FIELD') {
                      <select class="select" [ngModel]="r.source" (ngModelChange)="patch(i, { source: $event })" aria-label="Field">
                        <option value="">— not mapped —</option>
                        @for (p of sourcePaths(); track p.path) { <option [value]="p.path">{{ p.path }}{{ p.example ? '  e.g. ' + p.example : '' }}</option> }
                      </select>
                    } @else if (r.sourceType === 'CONSTANT') {
                      <input class="input" [ngModel]="r.source" (ngModelChange)="patch(i, { source: $event })" placeholder="Same value every time" />
                    } @else {
                      <input class="input mono" [ngModel]="r.source" (ngModelChange)="patch(i, { source: $event })" placeholder="{{ '{{' }}first}} {{ '{{' }}last}}" />
                    }
                  </div>
                  <div class="tx">
                    <select class="select" [ngModel]="r.transform" (ngModelChange)="patch(i, { transform: $event })" aria-label="Transform">
                      @for (t of transformKeys; track t) { <option [value]="t">{{ transforms[t] }}</option> }
                    </select>
                    <input class="input" [ngModel]="r.defaultValue" (ngModelChange)="patch(i, { defaultValue: $event })" placeholder="If empty use… (can use {{ ph('field') }})" />
                  </div>
                  <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="removeRule(i)" aria-label="Remove"><app-icon name="x" [size]="16" /></button>
                </div>
              } @empty { <app-empty icon="arrow-left-right" title="No fields yet" text="Click Auto-map, or add fields one by one." /> }
            </div>
            <div class="row map-foot">
              @if (f.direction === 'PUSH') { <button class="btn btn-outline btn-sm" type="button" (click)="addRule()"><app-icon name="plus" [size]="15" /> Add field</button> }
              <span class="spacer"></span>
              <button class="btn btn-ghost" type="button" (click)="go(2)">Back</button>
              <button class="btn btn-primary" type="button" [disabled]="!valid3()" (click)="go(4)">Next <app-icon name="chevron-right" [size]="16" /></button>
            </div>
          </div>
          <aside class="card preview">
            <div class="row"><strong><app-icon name="eye" [size]="16" /> Live preview</strong><span class="spacer"></span><span class="faint small">using sample data</span></div>
            @if (preview(); as p) {
              @if (f.direction === 'PUSH' && p.renderedPath) { <div class="small mono path">{{ f.httpMethod }} {{ connection()?.baseUrl }}{{ p.renderedPath }}</div> }
              @if (p.missingRequired.length) { <div class="warn">Still needed: {{ p.missingRequired.join(', ') }}</div> }
              @for (w of p.warnings; track w) { <div class="warn">{{ w }}</div> }
              <app-json-view [label]="f.direction === 'PUSH' ? 'What will be sent' : 'What one record becomes'" [value]="p.output" [maxHeight]="420" />
            } @else { <div class="skeleton" style="height:200px"></div> }
          </aside>
        </div>
      }

      <!-- STEP 4 -->
      @if (step() === 4) {
        <div class="card stack">
          <h3>Ready to go</h3>
          <div class="summary">
            <div class="kv"><span class="muted">Name</span><strong>{{ f.name }}</strong></div>
            <div class="kv"><span class="muted">System</span><span>{{ connection()?.name }}</span></div>
            @if (f.direction === 'PUSH') {
              <div class="kv"><span class="muted">When</span><span>{{ label(f.eventType) }}</span></div>
              <div class="kv"><span class="muted">Then</span><span class="mono">{{ f.httpMethod }} {{ connection()?.baseUrl }}{{ f.path || '' }}</span></div>
              <div class="kv"><span class="muted">Sends</span><span>{{ bodyTitle(f.bodyMode) }}@if (f.bodyMode === 'MAPPED') { ({{ mapping().length }} fields) }</span></div>
              @if (f.filterField) { <div class="kv"><span class="muted">Only if</span><span class="mono">{{ f.filterField }} = {{ f.filterValue }}</span></div> }
            } @else {
              <div class="kv"><span class="muted">Fetch</span><span class="mono">{{ f.httpMethod }} {{ connection()?.baseUrl }}{{ f.path || '' }}</span></div>
              <div class="kv"><span class="muted">Records become</span><span>{{ f.targetEntity }} ({{ mapping().length }} fields)</span></div>
              <div class="kv"><span class="muted">Schedule</span><span>{{ scheduleLabel() }}</span></div>
            }
          </div>
          <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="f.active" /> Switch this flow on</label>
          <div class="row wrap" style="gap:8px">
            <button class="btn btn-ghost" type="button" (click)="go(f.direction === 'PUSH' && f.bodyMode !== 'MAPPED' ? 2 : 3)">Back</button>
            <span class="spacer"></span>
            <button class="btn btn-outline" type="button" (click)="save(true)" [disabled]="saving()"><app-icon [name]="f.direction === 'PUSH' ? 'send' : 'eye'" [size]="16" />
              Save & {{ f.direction === 'PUSH' ? 'send a test' : 'dry run' }}</button>
            <button class="btn btn-primary" type="button" (click)="save(false)" [disabled]="saving()"><app-icon name="check" [size]="16" /> Save flow</button>
          </div>
          @if (testRun(); as d) {
            <div class="divider"></div>
            <div class="row wrap" style="gap:8px"><span class="badge" [class]="'badge ' + tone(d.run.status)">{{ d.run.status }}</span>
              <span class="small mono">{{ d.run.requestMethod }} {{ d.run.requestUrl }}</span><span class="spacer"></span>
              <span class="small">{{ d.run.responseStatus ? 'HTTP ' + d.run.responseStatus : '' }} · {{ d.run.durationMs }} ms</span></div>
            @if (d.run.error) { <div class="warn">{{ d.run.error }}</div> }
            @if (d.preview.length) { <app-json-view [label]="'Dry run — first ' + d.preview.length + ' record(s), nothing saved'" [value]="d.preview" [maxHeight]="300" /> }
            @else if (d.requestBody) { <app-json-view label="Sent" [value]="d.requestBody" [maxHeight]="220" /> }
            <app-json-view label="Their response" [value]="d.responseBody || '(empty)'" [maxHeight]="180" />
            @if (f.direction === 'PULL' && d.run.status !== 'FAILED') {
              <div class="row"><span class="muted small">Looks right?</span><button class="btn btn-success btn-sm" type="button" (click)="runNow()"><app-icon name="play" [size]="15" /> Run now for real</button></div>
            }
          }
        </div>
      }
    </div>
  `,
  styles: [`
    .stepper { list-style: none; margin: 0 0 18px; padding: 0; display: flex; gap: 8px; flex-wrap: wrap; }
    .stepper li { flex: 1 1 160px; }
    .stepper button { width: 100%; display: flex; align-items: center; gap: 10px; padding: 10px 12px; border-radius: var(--radius-sm); border: 1px solid var(--border);
      background: var(--surface); color: var(--text-muted); font-weight: 600; cursor: pointer; text-align: left; }
    .stepper button:disabled { cursor: not-allowed; opacity: .6; }
    .stepper .n { width: 26px; height: 26px; border-radius: 50%; display: grid; place-items: center; background: var(--surface-3); font-size: .82rem; flex: none; }
    .stepper li.on button { border-color: var(--primary); color: var(--text); box-shadow: 0 0 0 1px var(--primary); }
    .stepper li.on .n { background: var(--hero); color: #fff; }
    .stepper li.done .n { background: var(--success); color: #fff; }
    .choice-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; }
    .choice-grid.two { grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); }
    .choice { display: flex; flex-direction: column; gap: 6px; text-align: left; padding: 16px; border-radius: var(--radius); border: 1px solid var(--border);
      background: var(--surface); color: var(--text); cursor: pointer; transition: all .15s; }
    .choice app-icon { color: var(--primary); }
    .choice span { font-size: .84rem; color: var(--text-muted); line-height: 1.45; }
    .choice.small { padding: 12px; }
    .choice.small span { font-size: .78rem; }
    .choice:hover { border-color: var(--primary); }
    .choice.on { border-color: var(--primary); background: var(--primary-soft); box-shadow: 0 0 0 1px var(--primary); }
    .note { padding: 12px 14px; border-radius: var(--radius-sm); background: var(--surface-2); border: 1px solid var(--border); display: flex; flex-direction: column; gap: 10px; font-size: .9rem; line-height: 1.5; }
    .note.bad { background: var(--danger-soft); }
    .adv summary { cursor: pointer; color: var(--primary); font-weight: 600; }
    .map-layout { display: grid; grid-template-columns: minmax(0, 1fr) 380px; gap: 16px; align-items: start; }
    .map-head, .map-foot { padding: 14px 16px; gap: 8px; flex-wrap: wrap; }
    .map-head { border-bottom: 1px solid var(--border); }
    .map-foot { border-top: 1px solid var(--border); }
    .rules { display: flex; flex-direction: column; }
    .rule { display: grid; grid-template-columns: minmax(140px, 1fr) minmax(220px, 1.6fr) minmax(160px, 1fr) 34px; gap: 10px; padding: 10px 16px; align-items: start;
      border-bottom: 1px solid var(--border); }
    .rule.head { font-size: .75rem; text-transform: uppercase; letter-spacing: .04em; color: var(--text-faint); font-weight: 700; padding-top: 12px; padding-bottom: 8px; }
    .src, .tx { display: flex; flex-direction: column; gap: 6px; }
    .src .st { font-size: .8rem; height: 32px; }
    .tgt { display: flex; align-items: center; gap: 6px; }
    .req { font-size: .68rem; font-weight: 700; color: var(--danger); text-transform: uppercase; }
    .preview { position: sticky; top: calc(var(--topbar-h) + 16px); display: flex; flex-direction: column; gap: 10px; }
    .path { padding: 8px 10px; border-radius: var(--radius-sm); background: var(--surface-2); word-break: break-all; }
    .warn { padding: 8px 10px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); font-size: .84rem; white-space: pre-line; }
    .summary { max-width: 640px; }
    @media (max-width: 1100px) { .map-layout { grid-template-columns: 1fr; } .preview { position: static; } }
    @media (max-width: 760px) { .rule { grid-template-columns: 1fr; } .rule.head { display: none; } }
  `],
})
export class FlowEditorPage {
  private api = inject(IntegrationApi);
  private toast = inject(ToastService);
  private router = inject(Router);

  readonly id = input<string>();
  protected readonly flowId = computed(() => (this.id() && this.id() !== 'new' ? Number(this.id()) : null));

  protected readonly steps = [{ n: 1, label: 'Basics' }, { n: 2, label: 'Trigger / source' }, { n: 3, label: 'Match fields' }, { n: 4, label: 'Test & save' }];
  protected readonly schedules = SCHEDULES;
  protected readonly bodyModes = BODY_MODES;
  protected readonly transforms = TRANSFORMS;
  protected readonly transformKeys = Object.keys(TRANSFORMS);
  protected readonly label = eventLabel;
  protected readonly tone = statusTone;

  protected readonly step = signal(1);
  protected readonly meta = signal<ConnectorMetadata | null>(null);
  protected readonly events = signal<WebhookEventInfo[]>([]);
  protected readonly connections = signal<Connection[]>([]);
  protected readonly mapping = signal<MappingRule[]>([]);
  protected readonly pullSample = signal<unknown>(null);
  protected readonly sampleResult = signal<SampleResult | null>(null);
  protected readonly preview = signal<FlowPreview | null>(null);
  protected readonly testRun = signal<FlowRunDetail | null>(null);
  protected readonly fetching = signal(false);
  protected readonly saving = signal(false);
  private readonly rev = signal(0);
  private readonly preview$ = new Subject<void>();

  protected f = {
    name: '', connectionId: null as number | null, direction: 'PUSH' as FlowDirection, eventType: null as string | null, httpMethod: 'POST',
    path: '' as string | null, bodyMode: 'MAPPED' as BodyMode, filterField: null as string | null, filterValue: '' as string | null,
    recordsPath: null as string | null, targetEntity: null as string | null, scheduleMinutes: 60 as number | null, active: true,
  };

  protected readonly groups = computed(() => groupEvents(this.events()));
  protected readonly event = computed(() => { this.rev(); return this.events().find(e => e.name === this.f.eventType) ?? null; });
  protected readonly connection = computed(() => { this.rev(); return this.connections().find(c => c.id === this.f.connectionId) ?? null; });
  protected readonly target = computed(() => { this.rev(); return this.meta()?.targets.find(t => t.name === this.f.targetEntity) ?? null; });
  /** Fields the user can pick from, with an example value. */
  protected readonly sourcePaths = computed(() => {
    this.rev();
    const fields = this.f.direction === 'PUSH' ? (this.event()?.fields ?? {}) : (this.sampleResult()?.fields ?? flatten(this.pullSample()));
    return Object.entries(fields).map(([path, example]) => ({ path, example: example.length > 40 ? example.slice(0, 40) + '…' : example }));
  });
  protected readonly maxStep = computed(() => { this.rev(); this.mapping(); return !this.valid1() ? 1 : !this.valid2() ? 2 : 4; });

  constructor() {
    this.api.metadata().subscribe(m => this.meta.set(m));
    this.api.events().subscribe(e => this.events.set(e));
    this.api.connections().subscribe(c => {
      this.connections.set(c);
      if (!this.flowId() && c.length === 1 && this.f.connectionId === null) { this.f.connectionId = c[0].id; this.touch(); }
    });
    this.preview$.pipe(debounceTime(250), takeUntilDestroyed()).subscribe(() => this.runPreview());
    effect(() => {
      const id = this.flowId();
      if (id) untracked(() => this.api.flow(id).subscribe(fl => {
        this.f = { name: fl.name, connectionId: fl.connectionId, direction: fl.direction, eventType: fl.eventType, httpMethod: fl.httpMethod, path: fl.path ?? '',
          bodyMode: fl.bodyMode, filterField: fl.filterField, filterValue: fl.filterValue ?? '', recordsPath: fl.recordsPath, targetEntity: fl.targetEntity,
          scheduleMinutes: fl.scheduleMinutes ?? 0, active: fl.active };
        this.mapping.set(fl.mapping.map(r => ({ ...r, transform: r.transform ?? 'NONE', defaultValue: r.defaultValue ?? null })));
        if (fl.direction === 'PULL') this.pullSample.set(fl.sample);
        this.touch(true);
      }));
    });
  }

  // ---------- state helpers ----------
  protected touch(refreshPreview = false) {
    this.rev.update(v => v + 1);
    if (refreshPreview || this.step() === 3) this.preview$.next();
  }

  protected valid1() { return !!this.f.name.trim() && !!this.f.connectionId && !!this.f.direction; }
  protected valid2() { return this.f.direction === 'PUSH' ? !!this.f.eventType : !!this.f.targetEntity; }
  protected valid3() {
    if (this.f.direction === 'PUSH') return this.f.bodyMode !== 'MAPPED' || this.mapping().some(r => r.target && r.source);
    return !(this.preview()?.missingRequired.length);
  }

  protected go(n: number) {
    if (n > this.maxStep()) return;
    this.step.set(n);
    if (n === 3) {
      if (this.f.direction === 'PULL') this.ensureTargetRows();
      if (!this.mapping().length && this.f.direction === 'PUSH') this.autoMapStarter();
      this.preview$.next();
    }
  }

  protected setDirection(d: FlowDirection) {
    if (this.f.direction === d) return;
    this.f.direction = d;
    this.f.httpMethod = d === 'PUSH' ? 'POST' : 'GET';
    this.mapping.set([]);
    this.touch();
  }

  protected setTarget(name: string) {
    this.f.targetEntity = name;
    this.mapping.set([]);
    this.ensureTargetRows();
    this.touch(true);
  }

  protected fieldNames(fields: { label: string; required: boolean }[]) {
    return fields.map(x => x.label + (x.required ? '*' : '')).join(', ');
  }

  protected targetLabel(name: string) { return this.target()?.fields.find(x => x.name === name)?.label ?? name; }
  protected isRequired(name: string) { return !!this.target()?.fields.find(x => x.name === name)?.required; }
  protected bodyTitle(b: BodyMode) { return BODY_MODES.find(x => x.id === b)?.title ?? b; }
  protected scheduleLabel() { return SCHEDULES.find(s => s.v === (this.f.scheduleMinutes ?? 0))?.l ?? 'Every ' + this.f.scheduleMinutes + ' min'; }

  /** PULL: one row per Zivara field, keeping what was already mapped. */
  private ensureTargetRows() {
    const t = this.target();
    if (!t) return;
    const existing = this.mapping();
    this.mapping.set(t.fields.map(fl => existing.find(r => r.target === fl.name)
      ?? { target: fl.name, sourceType: 'FIELD' as SourceType, source: '', transform: 'NONE', defaultValue: null }));
    if (existing.every(r => !r.source) && this.sourcePaths().length) this.autoMap(true);
  }

  // ---------- mapping ----------
  protected patch(i: number, p: Partial<MappingRule>) {
    this.mapping.update(list => list.map((r, x) => (x === i ? { ...r, ...p } : r)));
    this.preview$.next();
  }

  protected addRule() {
    this.mapping.update(l => [...l, { target: '', sourceType: 'FIELD', source: '', transform: 'NONE', defaultValue: null }]);
  }

  protected removeRule(i: number) {
    this.mapping.update(l => l.filter((_, x) => x !== i));
    this.preview$.next();
  }

  /** PUSH: one row per field of the record ("document.*"), named after the field. */
  protected addAllDocumentFields() {
    const have = new Set(this.mapping().map(r => r.source));
    const rows = this.sourcePaths().filter(p => p.path.startsWith('document.') && !p.path.includes('[') && !have.has(p.path))
      .map(p => ({ target: p.path.slice('document.'.length), sourceType: 'FIELD' as SourceType, source: p.path, transform: 'NONE', defaultValue: null }));
    this.mapping.update(l => [...l.filter(r => r.target || r.source), ...rows]);
    this.preview$.next();
  }

  private autoMapStarter() {
    const docFields = this.sourcePaths().filter(p => p.path.startsWith('document.') && !p.path.includes('[') && p.path.split('.').length === 2).slice(0, 6);
    this.mapping.set(docFields.map(p => ({ target: p.path.slice(9), sourceType: 'FIELD' as SourceType, source: p.path, transform: 'NONE', defaultValue: null })));
  }

  protected autoMap(silent = false) {
    const targets = this.mapping().filter(r => r.target).map(r => r.target);
    if (!targets.length) { if (this.f.direction === 'PUSH') this.addAllDocumentFields(); return; }
    this.api.autoMap(targets, this.sourcePaths().map(p => p.path)).subscribe(suggested => {
      let filled = 0;
      this.mapping.update(list => list.map(r => {
        if (r.source) return r;
        const s = suggested.find(x => x.target === r.target);
        if (!s) return r;
        filled++;
        return { ...r, sourceType: 'FIELD', source: s.source };
      }));
      if (!silent) this.toast[filled ? 'success' : 'info'](filled ? `Matched ${filled} field(s) — check them in the preview` : 'Nothing obvious to match; pick the fields manually');
      this.preview$.next();
    });
  }

  private runPreview() {
    if (this.step() < 2) return;
    this.api.preview({ direction: this.f.direction, eventType: this.f.eventType, path: this.f.path, bodyMode: this.f.bodyMode, mapping: this.cleanRules(),
      targetEntity: this.f.targetEntity, sample: this.f.direction === 'PULL' ? (this.sampleResult()?.firstRecord ?? this.pullSample()) : null })
      .subscribe({ next: p => this.preview.set(p), error: () => {} });
  }

  private cleanRules(): MappingRule[] {
    return this.mapping().filter(r => r.target.trim() && (r.source || r.defaultValue))
      .map(r => ({ ...r, target: r.target.trim(), defaultValue: r.defaultValue || null }));
  }

  // ---------- PULL sample ----------
  protected fetchSample() {
    if (!this.f.connectionId) return;
    this.fetching.set(true);
    this.api.sample({ connectionId: this.f.connectionId, httpMethod: this.f.httpMethod, path: this.f.path || null, recordsPath: this.f.recordsPath }).subscribe({
      next: s => {
        this.fetching.set(false);
        // first time: pick the most likely list automatically
        if (!this.f.recordsPath && s.call.arrayPaths.length && !s.call.arrayPaths.includes('$')) {
          this.f.recordsPath = s.call.arrayPaths[0];
          this.fetchSample();
          return;
        }
        this.sampleResult.set(s);
        if (s.firstRecord) this.pullSample.set(s.firstRecord);
        this.touch(true);
      },
      error: () => this.fetching.set(false),
    });
  }

  // ---------- save / test ----------
  protected save(thenTest: boolean) {
    this.saving.set(true);
    const sample = this.f.direction === 'PULL' ? (this.sampleResult()?.firstRecord ?? this.pullSample()) : null;
    const body = { ...this.f, path: this.f.path || null, filterField: this.f.filterField || null, filterValue: this.f.filterValue || null,
      scheduleMinutes: this.f.scheduleMinutes || null, mapping: this.cleanRules(), sampleJson: sample ? JSON.stringify(sample) : null };
    this.api.saveFlow(body, this.flowId() ?? undefined).subscribe({
      next: saved => {
        this.saving.set(false);
        this.toast.success('Flow saved');
        if (!this.flowId()) this.router.navigate(['/integrations/connectors/flows', saved.id], { replaceUrl: true });
        if (thenTest) {
          this.api.testFlow(saved.id).subscribe(d => this.testRun.set(d));
        } else if (this.flowId()) {
          this.router.navigate(['/integrations/connectors']);
        }
      },
      error: () => this.saving.set(false),
    });
  }

  /** Shows {{name}} in templates. */
  protected ph(name: string) { return '{{' + name + '}}'; }

  protected runNow() {
    const id = this.flowId();
    if (!id || !confirm('Run now? Records will be created or updated in Zivara.')) return;
    this.api.runFlow(id).subscribe(d => {
      this.testRun.set(d);
      this.toast[d.run.status === 'FAILED' ? 'error' : 'success'](`${d.run.recordsOk} of ${d.run.recordsTotal} record(s) imported`);
    });
  }
}

/** Leaf paths of a JSON value with example values (mirrors the server's flatten). */
function flatten(v: unknown, prefix = '', out: Record<string, string> = {}, depth = 0): Record<string, string> {
  if (v === null || v === undefined || depth > 8) return out;
  if (Array.isArray(v)) {
    if (prefix) out[prefix] = `[${v.length} item(s)]`;
    if (v.length) flatten(v[0], prefix + '[0]', out, depth + 1);
  } else if (typeof v === 'object') {
    for (const [k, val] of Object.entries(v as Record<string, unknown>)) flatten(val, prefix ? prefix + '.' + k : k, out, depth + 1);
  } else if (prefix) {
    out[prefix] = String(v);
  }
  return out;
}
