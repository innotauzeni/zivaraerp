import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Flow, FlowRun, FlowRunDetail, RunStatus } from '../../core/models';
import { IntegrationApi } from '../../data/integration.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI, statusTone } from './integration-ui';

/** Connector run history: what was sent or fetched, and how many records worked. */
@Component({
  selector: 'app-runs-page',
  imports: [FormsModule, DatePipe, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Connectors" title="Run history" [subtitle]="total() + ' runs'">
        <select class="select" style="width:240px" [ngModel]="flowId()" (ngModelChange)="flowId.set($event); load(0)" aria-label="Flow">
          <option [ngValue]="null">All flows</option>
          @for (f of flows(); track f.id) { <option [ngValue]="f.id">{{ f.name }}</option> }
        </select>
        <select class="select" style="width:150px" [ngModel]="status()" (ngModelChange)="status.set($event); load(0)" aria-label="Status">
          <option value="">Any status</option><option value="SUCCESS">Success</option><option value="PARTIAL">Partial</option><option value="FAILED">Failed</option>
        </select>
        <button class="btn btn-outline" type="button" (click)="load(page())"><app-icon name="refresh-cw" [size]="16" /> Refresh</button>
      </app-page-header>
      <div class="card pad-0">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Status</th><th>Flow</th><th>Trigger</th><th>Request</th><th>Records</th><th>Time</th></tr></thead>
            <tbody>
              @for (r of items(); track r.id) {
                <tr class="clickable" (click)="open(r)">
                  <td><span class="badge" [class]="'badge ' + tone(r.status)">{{ r.status }}</span></td>
                  <td><strong>{{ r.flowName }}</strong>@if (r.error) { <br /><span class="small danger-text clamp">{{ r.error }}</span> }</td>
                  <td><span class="badge">{{ r.trigger }}</span></td>
                  <td class="small mono url">{{ r.requestMethod }} {{ r.requestUrl }}@if (r.responseStatus) { <br /><span class="faint">HTTP {{ r.responseStatus }} · {{ r.durationMs }} ms</span> }</td>
                  <td class="small">{{ r.recordsOk }}/{{ r.recordsTotal }} ok@if (r.recordsFailed) { · <span class="danger-text">{{ r.recordsFailed }} failed</span> }</td>
                  <td class="small" [title]="r.createdAt | date: 'medium'">{{ r.createdAt | ago }}</td>
                </tr>
              } @empty { <tr><td colspan="6"><app-empty icon="history" title="No runs yet" text="Runs appear when a flow is triggered by an event, its schedule, or Test / Run now." /></td></tr> }
            </tbody>
          </table>
        </div>
        <app-paginator [page]="page()" [size]="size()" [total]="total()" [sizes]="[20, 50, 100]"
                       (pageChange)="load($event)" (sizeChange)="size.set($event); load(0)" />
      </div>
    </div>

    <app-modal [title]="'Run #' + (detail()?.run?.id ?? '')" [open]="!!detail()" (closed)="detail.set(null)" [width]="760">
      @if (detail(); as d) {
        <div class="stack">
          <div class="row wrap" style="gap:8px"><span class="badge" [class]="'badge ' + tone(d.run.status)">{{ d.run.status }}</span>
            <strong>{{ d.run.flowName }}</strong><span class="muted small">{{ d.run.trigger }} · {{ d.run.createdAt | date: 'medium' }}</span></div>
          <div class="kv small"><span class="muted">Request</span><span class="mono">{{ d.run.requestMethod }} {{ d.run.requestUrl }}</span></div>
          <div class="kv small"><span class="muted">Response</span><span>{{ d.run.responseStatus ? 'HTTP ' + d.run.responseStatus : '—' }} · {{ d.run.durationMs }} ms</span></div>
          <div class="kv small"><span class="muted">Records</span><span>{{ d.run.recordsOk }} ok · {{ d.run.recordsFailed }} failed · {{ d.run.recordsTotal }} total</span></div>
          @if (d.run.error) { <div class="error-box">{{ d.run.error }}</div> }
          @if (d.requestBody) { <app-json-view label="Request body" [value]="d.requestBody" [maxHeight]="220" /> }
          <app-json-view label="Response body" [value]="d.responseBody || '(empty)'" [maxHeight]="260" />
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .clickable { cursor: pointer; }
    .danger-text { color: var(--danger); }
    .clamp { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; max-width: 360px; white-space: pre-line; }
    .url { max-width: 320px; overflow: hidden; text-overflow: ellipsis; }
    .error-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .88rem; white-space: pre-line; }
  `],
})
export class RunsPage {
  private api = inject(IntegrationApi);
  readonly flow = input<string>();
  protected readonly items = signal<FlowRun[]>([]);
  protected readonly flows = signal<Flow[]>([]);
  protected readonly flowId = signal<number | null>(null);
  protected readonly status = signal<RunStatus | ''>('');
  protected readonly page = signal(0);
  protected readonly size = signal(20);
  protected readonly total = signal(0);
  protected readonly detail = signal<FlowRunDetail | null>(null);
  protected readonly tone = statusTone;

  constructor() {
    this.api.flows().subscribe(f => this.flows.set(f));
    effect(() => { const f = this.flow(); untracked(() => { this.flowId.set(f ? +f : null); this.load(0); }); });
  }

  protected load(page: number) {
    this.api.runs({ flowId: this.flowId(), status: this.status(), page, size: this.size() })
      .subscribe(p => { this.items.set(p.content); this.total.set(p.totalElements); this.page.set(p.number); });
  }

  protected open(r: FlowRun) { this.api.run(r.id).subscribe(d => this.detail.set(d)); }
}
