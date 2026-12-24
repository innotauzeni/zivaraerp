import { ChangeDetectionStrategy, Component, computed, inject, input, model, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { WebhookEventInfo } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { IconComponent } from '../../shared/icon.component';

/** Pretty JSON (or plain text) block with a copy button and optional collapse. */
@Component({
  selector: 'app-json-view',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="jv" [class.collapsed]="collapsible() && !open()">
      @if (label() || collapsible()) {
        <div class="jv-head">
          @if (collapsible()) {
            <button type="button" class="jv-toggle" (click)="open.set(!open())" [attr.aria-expanded]="open()">
              <app-icon [name]="open() ? 'chevron-down' : 'chevron-right'" [size]="16" /> {{ label() || 'Payload structure (JSON)' }}</button>
          } @else { <span class="jv-label">{{ label() }}</span> }
          <span class="spacer"></span>
          @if (!collapsible() || open()) { <button type="button" class="btn btn-ghost btn-sm" (click)="copy()"><app-icon name="copy" [size]="14" /> Copy</button> }
        </div>
      }
      @if (!collapsible() || open()) { <pre [style.max-height.px]="maxHeight()">{{ text() }}</pre> }
    </div>
  `,
  styles: [`
    .jv { border: 1px solid var(--border); border-radius: var(--radius-sm); background: var(--surface-2); overflow: hidden; }
    .jv-head { display: flex; align-items: center; gap: 8px; padding: 6px 8px 6px 12px; border-bottom: 1px solid var(--border); }
    .collapsed .jv-head { border-bottom: 0; }
    .jv-toggle { display: inline-flex; align-items: center; gap: 6px; border: 0; background: none; color: var(--primary); font-weight: 600; cursor: pointer; padding: 4px 0; }
    .jv-label { font-weight: 600; font-size: .85rem; color: var(--text-muted); }
    pre { margin: 0; padding: 12px 14px; overflow: auto; font: .8rem/1.55 ui-monospace, SFMono-Regular, Consolas, monospace; white-space: pre; color: var(--text); }
  `],
})
export class JsonViewComponent {
  private toast = inject(ToastService);
  readonly value = input<unknown>(null);
  readonly label = input<string>('');
  readonly collapsible = input(false);
  readonly maxHeight = input(360);
  protected readonly open = signal(false);
  protected readonly text = computed(() => pretty(this.value()));

  protected copy() {
    navigator.clipboard?.writeText(this.text()).then(() => this.toast.success('Copied'));
  }
}

/** Editable list of name/value pairs (HTTP headers). */
@Component({
  selector: 'app-kv-editor',
  imports: [FormsModule, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack-sm">
      @for (row of rows(); track $index; let i = $index) {
        <div class="row kv-row">
          <input class="input" [placeholder]="keyPlaceholder()" [ngModel]="row.k" (ngModelChange)="set(i, 'k', $event)" [name]="'k' + i" />
          <input class="input" [placeholder]="valuePlaceholder()" [ngModel]="row.v" (ngModelChange)="set(i, 'v', $event)" [name]="'v' + i" />
          <button type="button" class="btn btn-ghost btn-icon btn-sm" (click)="remove(i)" aria-label="Remove"><app-icon name="x" [size]="16" /></button>
        </div>
      }
      <button type="button" class="btn btn-outline btn-sm add" (click)="add()"><app-icon name="plus" [size]="15" /> Add header</button>
    </div>
  `,
  styles: [`.kv-row { gap: 8px; } .kv-row .input { flex: 1; } .add { align-self: flex-start; }`],
})
export class KeyValueEditorComponent {
  readonly value = model<Record<string, string>>({});
  readonly keyPlaceholder = input('Header name');
  readonly valuePlaceholder = input('Value');
  protected readonly rows = signal<{ k: string; v: string }[]>([]);
  private seeded = false;

  constructor() {
    queueMicrotask(() => this.seed());
  }

  private seed() {
    if (this.seeded) return;
    this.seeded = true;
    this.rows.set(Object.entries(this.value() ?? {}).map(([k, v]) => ({ k, v })));
  }

  protected add() { this.seed(); this.rows.update(r => [...r, { k: '', v: '' }]); }
  protected remove(i: number) { this.rows.update(r => r.filter((_, x) => x !== i)); this.emit(); }
  protected set(i: number, f: 'k' | 'v', val: string) { this.rows.update(r => r.map((row, x) => (x === i ? { ...row, [f]: val } : row))); this.emit(); }
  private emit() {
    const out: Record<string, string> = {};
    for (const r of this.rows()) if (r.k.trim()) out[r.k.trim()] = r.v;
    this.value.set(out);
  }
}

export function pretty(v: unknown): string {
  if (v === null || v === undefined) return '';
  if (typeof v === 'string') {
    try { return JSON.stringify(JSON.parse(v), null, 2); } catch { return v; }
  }
  return JSON.stringify(v, null, 2);
}

/** Events grouped by area, in catalogue order, for <optgroup>s. */
export function groupEvents(events: WebhookEventInfo[]): { group: string; events: WebhookEventInfo[] }[] {
  const out: { group: string; events: WebhookEventInfo[] }[] = [];
  for (const e of events) {
    let g = out.find(x => x.group === e.group);
    if (!g) out.push(g = { group: e.group, events: [] });
    g.events.push(e);
  }
  return out;
}

export function statusTone(s: string | null | undefined): string {
  switch (s) {
    case 'SUCCESS': return 'success';
    case 'FAILED': return 'danger';
    case 'RETRYING': case 'PARTIAL': case 'PENDING': return 'warning';
    default: return '';
  }
}

/** Human label for an event name: "OrderPaid" → "Order paid". */
export function eventLabel(name: string | null | undefined): string {
  if (!name) return '';
  if (name === '*') return 'All events';
  const s = name.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

export const INTEGRATION_UI = [JsonViewComponent, KeyValueEditorComponent] as const;
