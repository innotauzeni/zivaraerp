import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { GatewayAudience, GatewayPreset, GatewayTestResult, GatewayType, PaymentGatewayInfo } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { PaymentsApi } from '../../data/payments.api';
import { UI } from '../../shared/ui';
import { INTEGRATION_UI } from '../integrations/integration-ui';

type Tab = 'general' | 'keys' | 'recipe' | 'webhook';
interface Step { method: string; url: string; headers: Record<string, string>; bodyType: string; body: string; }

const ICONS = ['credit-card', 'wallet', 'smartphone', 'landmark', 'banknote', 'plug', 'globe'];
const PLACEHOLDERS: [string, string][] = [
  ['order.reference', 'Our order number, e.g. EL-20250115-ABC123'], ['order.amount', 'Amount with 2 decimals, e.g. 25.00'],
  ['order.amountMinor', 'Amount in cents, e.g. 2500'], ['order.currency', 'e.g. USD'], ['order.description', 'Course titles'],
  ['buyer.email', 'Buyer email'], ['buyer.name', 'Buyer full name'], ['buyer.phone', '0771234567'], ['buyer.phoneIntl', '263771234567'],
  ['buyer.phoneE164', '+263771234567'], ['urls.return', 'Where the buyer comes back'], ['urls.cancel', 'Cancel page'],
  ['urls.webhook', 'This gateway’s webhook URL'], ['secret.NAME', 'A key from the Keys tab'], ['token', 'Token from the sign-in step'],
  ['providerReference', 'Gateway’s id (status check)'], ['brand', 'Site name'], ['uuid', 'Random unique id'], ['now.iso', 'Current time'],
];

/** Admin › Payment gateways: Stripe, PayPal and no-code custom gateways (EcoCash, banks, Paystack…). */
@Component({
  selector: 'app-payment-gateways-page',
  imports: [FormsModule, ...UI, ...INTEGRATION_UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Payment gateways" subtitle="Choose how buyers can pay. Keys are stored encrypted.">
        <button class="btn btn-primary" type="button" (click)="presetOpen.set(true)"><app-icon name="plus" [size]="16" /> Add gateway</button>
      </app-page-header>

      <div class="grid">
        @for (g of gateways(); track g.id) {
          <div class="card gw" [class.off]="!g.enabled">
            <div class="row">
              <span class="gw-icon"><app-icon [name]="g.icon || 'credit-card'" [size]="20" /></span>
              <div class="stack-sm" style="gap:2px;flex:1;min-width:0"><strong class="truncate">{{ g.name }}</strong>
                <span class="faint small">{{ typeLabel(g.type) }} · code {{ g.code }}</span></div>
              <label class="toggle" [title]="g.enabled ? 'On' : 'Off'"><input type="checkbox" [checked]="g.enabled" (change)="toggle(g)" /><span></span></label>
            </div>
            <div class="row wrap" style="gap:6px">
              <span class="badge" [class.success]="g.enabled">{{ g.enabled ? 'ON' : 'OFF' }}</span>
              @if (g.testMode) { <span class="badge warning">Test mode</span> } @else { <span class="badge primary">Live</span> }
              @if (g.availableFor !== 'ALL') { <span class="badge">{{ g.availableFor === 'ORGANIZATION' ? 'Organisations only' : 'Individuals only' }}</span> }
              @if (g.currencies) { <span class="badge">{{ g.currencies }}</span> }
              @if (g.requiresPhone) { <span class="badge">Needs phone</span> }
              <span class="badge">{{ g.orders }} order{{ g.orders === 1 ? '' : 's' }}</span>
            </div>
            <div class="webhook small"><span class="faint">Webhook URL</span>
              <div class="row"><code class="truncate">{{ g.webhookUrl }}</code>
                <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="copy(g.webhookUrl)" aria-label="Copy"><app-icon name="copy" [size]="14" /></button></div></div>
            <div class="row acts">
              <button class="btn btn-outline btn-sm" type="button" (click)="edit(g)"><app-icon name="pencil" [size]="14" /> Edit</button>
              <button class="btn btn-outline btn-sm" type="button" (click)="openTest(g)"><app-icon name="play" [size]="14" /> Test</button>
              <span class="spacer"></span>
              <button class="btn btn-ghost btn-icon btn-sm danger" type="button" (click)="remove(g)" aria-label="Delete"><app-icon name="trash-2" [size]="15" /></button>
            </div>
          </div>
        } @empty {
          <div class="card full"><app-empty icon="credit-card" title="No gateways yet"
            text="Add Stripe, PayPal, Paystack, Flutterwave, EcoCash or your bank's payment page. Paynow (EcoCash, OneMoney, ZimSwitch cards) is set in the server settings.">
            <button class="btn btn-primary" type="button" (click)="presetOpen.set(true)">Add gateway</button></app-empty></div>
        }
      </div>
    </div>

    <!-- choose a starting point -->
    <app-modal title="Add a payment gateway" [open]="presetOpen()" (closed)="presetOpen.set(false)" [width]="820">
      @if (presetOpen()) {
        <div class="presets">
          @for (p of presets(); track p.id) {
            <button type="button" class="preset" (click)="startFrom(p)">
              <div class="row"><app-icon [name]="p.icon" [size]="20" /><strong>{{ p.name }}</strong><span class="spacer"></span>
                @if (p.verified) { <span class="badge success">Ready</span> } @else { <span class="badge warning">Template</span> }</div>
              <span class="muted small">{{ p.description }}</span>
              <span class="faint small">{{ p.type === 'CUSTOM' ? 'No-code integration' : 'Built-in' }}{{ p.currencies ? ' · ' + p.currencies : '' }}</span>
            </button>
          }
        </div>
      }
    </app-modal>

    <!-- editor -->
    <app-modal [title]="(f.id ? 'Edit ' : 'New ') + (f.name || 'gateway')" [open]="editorOpen()" (closed)="editorOpen.set(false)" [width]="900">
      @if (editorOpen()) {
        @if (notes()) { <div class="note"><app-icon name="info" [size]="16" /> <span>{{ notes() }}@if (docsUrl()) { <a [href]="docsUrl()" target="_blank" rel="noopener"> Provider docs ↗</a> }</span></div> }
        <div class="tabs" style="margin:10px 0 14px">
          <button class="tab" [class.active]="tab() === 'general'" (click)="tab.set('general')">General</button>
          <button class="tab" [class.active]="tab() === 'keys'" (click)="tab.set('keys')">Keys</button>
          @if (f.type === 'CUSTOM') { <button class="tab" [class.active]="tab() === 'recipe'" (click)="tab.set('recipe')">How it connects</button> }
          <button class="tab" [class.active]="tab() === 'webhook'" (click)="tab.set('webhook')">Webhook</button>
        </div>

        @if (tab() === 'general') {
          <div class="stack">
            <div class="grid-2">
              <div class="field"><label for="gn">Name shown to buyers</label><input id="gn" class="input" [(ngModel)]="f.name" maxlength="100" /></div>
              <div class="field"><label for="gc">Code</label><input id="gc" class="input mono" [(ngModel)]="f.code" [disabled]="!!f.id" maxlength="60" placeholder="auto from name" />
                <span class="hint">Used in the webhook URL; cannot change later.</span></div>
            </div>
            <div class="field"><label for="gd">Short description</label><input id="gd" class="input" [(ngModel)]="f.description" maxlength="300" placeholder="e.g. Visa, Mastercard and wallets" /></div>
            <div class="grid-2">
              <div class="field"><span class="label">Icon</span>
                <div class="row wrap" style="gap:6px">@for (i of icons; track i) {
                  <button type="button" class="icon-pick" [class.on]="f.icon === i" (click)="f.icon = i" [attr.aria-label]="i"><app-icon [name]="i" [size]="18" /></button> }</div></div>
              <div class="field"><label for="ga">Offer to</label>
                <select id="ga" class="select" [(ngModel)]="f.availableFor">
                  <option value="ALL">Everyone</option><option value="PERSONAL">Individual buyers only</option><option value="ORGANIZATION">Organisations only</option>
                </select></div>
            </div>
            <div class="grid-2">
              <div class="field"><label for="gcur">Currencies</label><input id="gcur" class="input" [(ngModel)]="f.currencies" placeholder="USD,ZWG — empty = any" />
                <span class="hint">Hidden at checkout if the store currency is not listed.</span></div>
              <div class="field"><label for="gs">Position in the list</label><input id="gs" class="input" type="number" [(ngModel)]="f.sortOrder" /></div>
            </div>
            @if (f.type === 'IVERI') {
              <div class="settings">
                <strong>iVeri settings</strong>
                <div class="grid-3">
                  <div class="field"><label>Merchant city</label><input class="input" [(ngModel)]="settings.merchantCity" placeholder="Harare" /></div>
                  <div class="field"><label>EcoCash PAN prefix</label><input class="input mono" [(ngModel)]="settings.panPrefix" placeholder="910012" /></div>
                  <div class="field"><label>Phone format in PAN</label><select class="select" [(ngModel)]="settings.phoneFormat">
                    <option value="LOCAL">0771234567</option><option value="INTL">263771234567</option></select></div>
                  <div class="field"><label>Wait for approval (seconds)</label><input class="input" type="number" min="30" [(ngModel)]="settings.timeoutSeconds" /></div>
                  <div class="field span2"><label>Endpoint</label><input class="input mono" [(ngModel)]="settings.endpoint" placeholder="https://portal.host.iveri.com/api/transactions" /></div>
                </div>
              </div>
            }
            @if (f.type === 'OPPWA') {
              <div class="settings">
                <strong>OPPWA settings</strong>
                <div class="grid-3">
                  <div class="field"><label>Card brands</label><input class="input mono" [(ngModel)]="settings.brands" placeholder="PRIVATE_LABEL VISA MASTER" />
                    <span class="hint">ZimSwitch = PRIVATE_LABEL on most entities.</span></div>
                  <div class="field"><label>Payment type</label><select class="select" [(ngModel)]="settings.paymentType"><option value="DB">DB — debit (charge now)</option><option value="PA">PA — pre-authorise</option></select></div>
                  <div class="field"><label>Server (optional)</label><input class="input mono" [(ngModel)]="settings.baseUrl" placeholder="auto: eu-test / eu-prod.oppwa.com" /></div>
                </div>
              </div>
            }
            <div class="checks">
              <label><input type="checkbox" [(ngModel)]="f.testMode" /> Test mode <span class="faint">(sandbox keys; buyers see a “Test mode” badge)</span></label>
              @if (f.type === 'CUSTOM' || f.type === 'IVERI') { <label><input type="checkbox" [(ngModel)]="f.requiresPhone" /> Ask the buyer for a mobile number <span class="faint">(mobile money)</span></label> }
              <label><input type="checkbox" [(ngModel)]="f.enabled" /> Switched on — show at checkout</label>
            </div>
          </div>
        }

        @if (tab() === 'keys') {
          <div class="stack">
            <p class="muted small">Paste the keys from the provider's dashboard. Saved keys are shown masked; leave a field empty to keep it.</p>
            @for (k of secretNames(); track k) {
              <div class="field"><label [for]="'s-' + k">{{ secretLabel(k) }} <code class="faint">secret.{{ k }}</code></label>
                <div class="row"><input [id]="'s-' + k" class="input mono" type="password" autocomplete="new-password" [(ngModel)]="secretInputs[k]"
                       [placeholder]="f.savedSecrets[k] ? 'Saved ' + f.savedSecrets[k] + ' — leave empty to keep' : 'Paste it here'" />
                  @if (f.type === 'CUSTOM') { <button class="btn btn-ghost btn-icon btn-sm" type="button" (click)="removeSecret(k)" aria-label="Remove"><app-icon name="x" [size]="16" /></button> }</div></div>
            }
            @if (f.type === 'CUSTOM') {
              <div class="row" style="gap:8px"><input class="input mono" [(ngModel)]="newSecret" placeholder="new key name, e.g. merchantId" style="max-width:280px" />
                <button class="btn btn-outline btn-sm" type="button" (click)="addSecret()" [disabled]="!newSecret.trim()"><app-icon name="plus" [size]="14" /> Add key</button></div>
            }
          </div>
        }

        @if (tab() === 'recipe' && f.type === 'CUSTOM') {
          <div class="recipe">
            <details class="ph"><summary><app-icon name="braces" [size]="15" /> Placeholders you can use in URLs, headers and bodies</summary>
              <div class="ph-grid">@for (p of placeholders; track p[0]) { <code>{{ ph(p[0]) }}</code><span class="faint small">{{ p[1] }}</span> }</div></details>

            <section>
              <label class="sec-head"><input type="checkbox" [(ngModel)]="useToken" /> <strong>1. Sign in first</strong> <span class="faint small">(only for OAuth gateways that need an access token)</span></label>
              @if (useToken) {
                <div class="grid-3"><div class="field"><label>Method</label><select class="select" [(ngModel)]="cfg.token.method"><option>POST</option><option>GET</option></select></div>
                  <div class="field span2"><label>URL</label><input class="input mono" [(ngModel)]="cfg.token.url" placeholder="https://api.example.com/oauth/token" /></div></div>
                <div class="field"><label>Headers</label><app-kv-editor [(value)]="cfg.token.headers" /></div>
                <div class="grid-3"><div class="field"><label>Body type</label><select class="select" [(ngModel)]="cfg.token.bodyType"><option>FORM</option><option>JSON</option><option>NONE</option></select></div>
                  <div class="field"><label>Token is at</label><input class="input mono" [(ngModel)]="cfg.token.tokenPath" placeholder="access_token" /></div>
                  <div class="field"><label>Reuse for (seconds)</label><input class="input" type="number" [(ngModel)]="cfg.token.cacheSeconds" /></div></div>
                <div class="field"><label>Body (JSON; FORM sends its fields as a form)</label><textarea class="input mono" rows="4" [(ngModel)]="cfg.token.body"></textarea></div>
              }
            </section>

            <section>
              <div class="sec-head"><strong>2. Start the payment</strong></div>
              <div class="grid-3"><div class="field"><label>Method</label><select class="select" [(ngModel)]="cfg.initiate.method"><option>POST</option><option>PUT</option><option>GET</option></select></div>
                <div class="field span2"><label>URL</label><input class="input mono" [(ngModel)]="cfg.initiate.url" placeholder="https://api.provider.com/payments" /></div></div>
              <div class="field"><label>Headers</label><app-kv-editor [(value)]="cfg.initiate.headers" /></div>
              <div class="field"><label>Body type</label><select class="select" style="max-width:200px" [(ngModel)]="cfg.initiate.bodyType"><option>JSON</option><option>FORM</option><option>NONE</option></select></div>
              <div class="field"><label>Body</label><textarea class="input mono" rows="8" [(ngModel)]="cfg.initiate.body"></textarea>
                <span class="hint">Write it as JSON with placeholders. Text values go in quotes: <code>"{{ ph('buyer.email') }}"</code>; numbers without: <code>{{ ph('order.amountMinor') }}</code>.</span></div>
            </section>

            <section>
              <div class="sec-head"><strong>3. Read the reply</strong> <span class="faint small">dot paths, e.g. data.link</span></div>
              <div class="grid-3">
                <div class="field"><label>Payment page link at</label><input class="input mono" [(ngModel)]="cfg.response.redirectUrlPath" placeholder="data.link" /></div>
                <div class="field"><label>Their reference at</label><input class="input mono" [(ngModel)]="cfg.response.providerReferencePath" placeholder="data.id" /></div>
                <div class="field"><label>Error message at</label><input class="input mono" [(ngModel)]="cfg.response.errorPath" placeholder="message" /></div>
                <div class="field"><label>Success flag at</label><input class="input mono" [(ngModel)]="cfg.response.successPath" placeholder="status (optional)" /></div>
                <div class="field"><label>…which means success when</label><input class="input" [(ngModel)]="cfg.response.successValues" placeholder="true,success" /></div>
                <div class="field"><label>Instructions at</label><input class="input mono" [(ngModel)]="cfg.response.instructionsPath" placeholder="optional" /></div>
              </div>
              <div class="field"><label>Instructions shown to the buyer <span class="faint">(e.g. for phone prompts)</span></label>
                <input class="input" [(ngModel)]="cfg.instructions" placeholder="Approve the payment on your phone" /></div>
            </section>

            <section>
              <label class="sec-head"><input type="checkbox" [(ngModel)]="usePoll" /> <strong>4. Check the status</strong> <span class="faint small">(recommended — this is how payments are confirmed safely)</span></label>
              @if (usePoll) {
                <div class="grid-3"><div class="field"><label>Method</label><select class="select" [(ngModel)]="cfg.poll.method"><option>GET</option><option>POST</option></select></div>
                  <div class="field span2"><label>URL</label><input class="input mono" [(ngModel)]="cfg.poll.url" [placeholder]="'https://api.provider.com/payments/' + ph('order.reference')" /></div></div>
                <div class="field"><label>Headers</label><app-kv-editor [(value)]="cfg.poll.headers" /></div>
                @if (cfg.poll.method === 'POST') {
                  <div class="field"><label>Body</label><textarea class="input mono" rows="4" [(ngModel)]="cfg.poll.body"></textarea></div>
                }
              }
              <div class="grid-3">
                <div class="field"><label>Status at</label><input class="input mono" [(ngModel)]="cfg.status.statusPath" placeholder="data.status" /></div>
                <div class="field"><label>Amount paid at</label><input class="input mono" [(ngModel)]="cfg.status.amountPath" placeholder="data.amount" /></div>
                <div class="field"><label>Divide amount by</label><input class="input" type="number" [(ngModel)]="cfg.status.amountDivisor" />
                  <span class="hint">100 if it is in cents.</span></div>
                <div class="field"><label>“Paid” values</label><input class="input" [(ngModel)]="cfg.status.paidValues" placeholder="success,paid" /></div>
                <div class="field"><label>“Failed” values</label><input class="input" [(ngModel)]="cfg.status.failedValues" placeholder="failed" /></div>
                <div class="field"><label>“Cancelled” values</label><input class="input" [(ngModel)]="cfg.status.cancelledValues" placeholder="cancelled" /></div>
              </div>
            </section>
          </div>
        }

        @if (tab() === 'webhook') {
          <div class="stack">
            <div class="field"><span class="label">Give this URL to the provider</span>
              <div class="row"><input class="input mono" readonly [value]="f.webhookUrl || 'Save the gateway to get its webhook URL'" />
                @if (f.webhookUrl) { <button class="btn btn-outline" type="button" (click)="copy(f.webhookUrl)"><app-icon name="copy" [size]="15" /> Copy</button> }</div>
              <span class="hint">It must be reachable from the internet (use your public domain in production).</span></div>
            @if (f.type === 'CUSTOM') {
              <div class="grid-3">
                <div class="field"><label>Reference is at</label><input class="input mono" [(ngModel)]="cfg.webhook.referencePath" placeholder="data.reference" /></div>
                <div class="field"><label>That reference is</label><select class="select" [(ngModel)]="cfg.webhook.referenceKind"><option value="ORDER">our order number</option><option value="PROVIDER">their transaction id</option></select></div>
                <div class="field"><label>Signature check</label><select class="select" [(ngModel)]="cfg.webhook.signatureMode">
                  <option value="NONE">None</option><option value="HMAC_SHA256">HMAC-SHA256 of body</option><option value="HMAC_SHA512">HMAC-SHA512 of body</option><option value="HEADER_EQUALS">Header equals a secret</option></select></div>
              </div>
              @if (cfg.webhook.signatureMode !== 'NONE') {
                <div class="grid-3">
                  <div class="field"><label>Signature header</label><input class="input mono" [(ngModel)]="cfg.webhook.signatureHeader" placeholder="X-Signature" /></div>
                  <div class="field"><label>Secret (key name)</label><select class="select" [(ngModel)]="cfg.webhook.signatureSecret">@for (k of secretNames(); track k) { <option [value]="k">{{ k }}</option> }</select></div>
                  @if (cfg.webhook.signatureMode !== 'HEADER_EQUALS') {
                    <div class="field"><label>Encoding</label><select class="select" [(ngModel)]="cfg.webhook.signatureEncoding"><option value="HEX">hex</option><option value="BASE64">base64</option></select></div>
                    <div class="field"><label>Prefix to strip</label><input class="input mono" [(ngModel)]="cfg.webhook.signaturePrefix" placeholder="e.g. sha256=" /></div>
                  }
                </div>
                @if (!usePoll) {
                  <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="cfg.webhook.trustStatus" /> Trust the status in signed webhooks (uses “Status at” from step 4)</label>
                }
              }
              @if (!usePoll && (cfg.webhook.signatureMode === 'NONE' || !cfg.webhook.trustStatus)) {
                <div class="warn">Payments can't be confirmed yet: add a “Check the status” request (step 4), or a signed webhook that is trusted.</div>
              }
              <p class="muted small">Webhooks only trigger a status check when step 4 is set, so a fake webhook can never mark an order as paid.</p>
            } @else {
              <p class="muted small">{{ webhookHelp() }}</p>
            }
          </div>
        }

        <div class="row foot"><span class="spacer"></span>
          <button class="btn btn-ghost" type="button" (click)="editorOpen.set(false)">Cancel</button>
          <button class="btn btn-primary" type="button" (click)="save()" [disabled]="busy() || !f.name.trim()">Save gateway</button></div>
      }
    </app-modal>

    <!-- test -->
    <app-modal [title]="'Test ' + (testing()?.name ?? '')" [open]="!!testing()" (closed)="testing.set(null)" [width]="820">
      @if (testing(); as g) {
        <div class="stack">
          <p class="muted small">Sends a real “start payment” request for a small amount. No order is created; in test mode no money moves.</p>
          <div class="grid-3">
            <div class="field"><label>Amount ({{ currencyHint() }})</label><input class="input" type="number" min="0.5" step="0.5" [(ngModel)]="test.amount" /></div>
            <div class="field"><label>Buyer email</label><input class="input" [(ngModel)]="test.email" placeholder="test.buyer@example.com" /></div>
            @if (g.requiresPhone) { <div class="field"><label>Mobile number</label><input class="input" [(ngModel)]="test.phone" placeholder="0771234567" /></div> }
          </div>
          <div class="row"><button class="btn btn-primary" type="button" (click)="runTest(g)" [disabled]="busy()"><app-icon name="play" [size]="15" /> {{ busy() ? 'Running…' : 'Test start payment' }}</button></div>
          @if (testResult(); as r) {
            <div class="result" [class.bad]="!r.ok">
              <div class="row wrap" style="gap:8px"><span class="badge" [class.success]="r.ok" [class.danger]="!r.ok">{{ r.ok ? 'Works' : 'Failed' }}</span>
                <span class="small">{{ r.status }} · reference {{ r.reference }}</span></div>
              @if (r.error) { <div class="err">{{ r.error }}</div> }
              @if (r.redirectUrl) {
                <div class="row wrap" style="gap:8px"><a class="btn btn-primary btn-sm" [href]="r.redirectUrl" target="_blank" rel="noopener"><app-icon name="external-link" [size]="14" /> Open payment page</a>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="copy(r.redirectUrl)"><app-icon name="copy" [size]="14" /> Copy link</button></div>
                <div class="small link">{{ r.redirectUrl }}</div>
                <div class="faint small">Opens in a new tab. After paying (test card 4242 4242 4242 4242 for Stripe) you come back to a “Gateway test finished” page — test payments don't create orders.</div>
              }
              @if (r.providerReference) { <div class="small">Their reference: <code>{{ r.providerReference }}</code></div> }
              @if (r.instructions) { <div class="small">Buyer sees: {{ r.instructions }}</div> }
            </div>
            @for (c of r.calls; track $index) {
              <div class="call">
                <div class="row wrap" style="gap:8px"><span class="badge primary">{{ c.method }}</span><span class="mono small truncate" style="flex:1">{{ c.url }}</span>
                  <span class="badge" [class.success]="c.status >= 200 && c.status < 300" [class.danger]="c.status >= 400 || !!c.error">{{ c.error ? 'error' : 'HTTP ' + c.status }}</span>
                  <span class="faint small">{{ c.durationMs }} ms</span></div>
                @if (c.error) { <div class="err">{{ c.error }}</div> }
                <app-json-view [collapsible]="true" label="Request headers" [value]="c.headers" [maxHeight]="160" />
                @if (c.body) { <app-json-view [collapsible]="true" label="Request body" [value]="c.body" [maxHeight]="220" /> }
                <app-json-view label="Response" [value]="c.response || '(empty)'" [maxHeight]="220" />
              </div>
            }
          }
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(330px, 1fr)); gap: 14px; }
    .gw { display: flex; flex-direction: column; gap: 12px; }
    .gw.off { opacity: .7; }
    .gw-icon { width: 40px; height: 40px; border-radius: 12px; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); flex: none; }
    .webhook code { font-size: .75rem; flex: 1; min-width: 0; }
    .acts { gap: 6px; }
    .full { grid-column: 1 / -1; }
    .danger { color: var(--danger); }
    .presets { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 10px; }
    .preset { display: flex; flex-direction: column; gap: 6px; text-align: left; padding: 14px; border-radius: var(--radius); border: 1px solid var(--border);
      background: var(--surface); color: var(--text); cursor: pointer; }
    .preset:hover { border-color: var(--primary); background: var(--primary-soft); }
    .preset app-icon { color: var(--primary); }
    .note { display: flex; gap: 8px; align-items: flex-start; padding: 10px 12px; border-radius: var(--radius-sm); background: var(--info-soft); font-size: .86rem; line-height: 1.5; }
    .checks { display: flex; flex-direction: column; gap: 8px; }
    .settings { padding: 14px; border: 1px solid var(--border); border-radius: var(--radius); display: flex; flex-direction: column; gap: 10px; }
    .checks label { display: flex; gap: 8px; align-items: center; }
    .icon-pick { width: 38px; height: 38px; border-radius: 10px; border: 1px solid var(--border); background: var(--surface); display: grid; place-items: center; cursor: pointer; color: var(--text-muted); }
    .icon-pick.on { border-color: var(--primary); color: var(--primary); background: var(--primary-soft); }
    .recipe { display: flex; flex-direction: column; gap: 14px; }
    .recipe section { padding: 14px; border: 1px solid var(--border); border-radius: var(--radius); display: flex; flex-direction: column; gap: 10px; }
    .sec-head { display: flex; align-items: center; gap: 8px; }
    .grid-3 { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
    .span2 { grid-column: span 2; }
    textarea.mono { font-size: .82rem; resize: vertical; }
    .ph summary { cursor: pointer; color: var(--primary); font-weight: 600; display: inline-flex; gap: 6px; align-items: center; }
    .ph-grid { display: grid; grid-template-columns: auto 1fr; gap: 4px 14px; margin-top: 10px; }
    .warn { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); font-size: .86rem; }
    .foot { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--border); gap: 8px; }
    .result { padding: 12px; border-radius: var(--radius-sm); background: var(--success-soft); display: flex; flex-direction: column; gap: 6px; }
    .result.bad { background: var(--danger-soft); }
    .result .link { word-break: break-all; color: var(--text-muted); }
    .result code { word-break: break-all; }
    .err { color: var(--danger); font-size: .86rem; white-space: pre-line; }
    .call { padding: 12px; border: 1px solid var(--border); border-radius: var(--radius-sm); display: flex; flex-direction: column; gap: 8px; }
    .toggle { position: relative; width: 40px; height: 22px; flex: none; cursor: pointer; }
    .toggle input { opacity: 0; width: 0; height: 0; }
    .toggle span { position: absolute; inset: 0; border-radius: 999px; background: var(--surface-3); transition: .2s; }
    .toggle span::after { content: ''; position: absolute; top: 3px; left: 3px; width: 16px; height: 16px; border-radius: 50%; background: #fff; transition: .2s; box-shadow: 0 1px 3px rgba(0,0,0,.3); }
    .toggle input:checked + span { background: var(--success); }
    .toggle input:checked + span::after { transform: translateX(18px); }
    @media (max-width: 760px) { .grid-3 { grid-template-columns: 1fr; } .span2 { grid-column: auto; } }
  `],
})
export class PaymentGatewaysPage {
  private api = inject(PaymentsApi);
  private toast = inject(ToastService);

  protected readonly icons = ICONS;
  protected readonly placeholders = PLACEHOLDERS;
  protected readonly gateways = signal<PaymentGatewayInfo[]>([]);
  protected readonly presets = signal<GatewayPreset[]>([]);
  protected readonly presetOpen = signal(false);
  protected readonly editorOpen = signal(false);
  protected readonly tab = signal<Tab>('general');
  protected readonly busy = signal(false);
  protected readonly notes = signal<string | null>(null);
  protected readonly docsUrl = signal<string | null>(null);
  protected readonly testing = signal<PaymentGatewayInfo | null>(null);
  protected readonly testResult = signal<GatewayTestResult | null>(null);
  private readonly secretList = signal<string[]>([]);
  protected readonly secretNames = computed(() => this.secretList());

  protected f = this.blank();
  protected cfg: any = this.emptyCfg();
  /** Settings of built-in iVeri / OPPWA gateways. */
  protected settings: any = {};
  protected useToken = false;
  protected usePoll = true;
  protected secretInputs: Record<string, string> = {};
  private removedSecrets = new Set<string>();
  protected newSecret = '';
  protected test = { amount: 1, email: '', phone: '' };

  constructor() {
    this.load();
    this.api.presets().subscribe(p => this.presets.set(p));
  }

  private load() { this.api.gateways().subscribe(g => this.gateways.set(g)); }

  private blank() {
    return { id: null as number | null, code: '', name: '', type: 'CUSTOM' as GatewayType, description: '', icon: 'credit-card', enabled: false, testMode: true,
      requiresPhone: false, availableFor: 'ALL' as GatewayAudience, currencies: '', sortOrder: 0, webhookUrl: '', savedSecrets: {} as Record<string, string> };
  }

  private emptyStep(method = 'POST', bodyType = 'JSON'): Step { return { method, url: '', headers: {}, bodyType, body: '' }; }

  private emptyCfg() {
    return {
      token: { ...this.emptyStep('POST', 'FORM'), tokenPath: 'access_token', cacheSeconds: 3000 },
      initiate: this.emptyStep(),
      response: { successPath: '', successValues: '', redirectUrlPath: '', providerReferencePath: '', instructionsPath: '', errorPath: 'message', statusPath: '' },
      instructions: '',
      poll: this.emptyStep('GET', 'NONE'),
      status: { statusPath: '', amountPath: '', amountDivisor: 1, providerReferencePath: '', paidValues: '', failedValues: '', cancelledValues: '' },
      webhook: { referencePath: '', referenceKind: 'ORDER', signatureMode: 'NONE', signatureHeader: '', signatureSecret: 'webhookSecret',
        signatureEncoding: 'HEX', signaturePrefix: '', trustStatus: false, statusPath: '' },
    };
  }

  /** Fills missing sections so the form can bind to every field. */
  private loadCfg(config: any) {
    this.settings = { ...(config ?? {}) };
    const base = this.emptyCfg();
    const c = JSON.parse(JSON.stringify(config ?? {}));
    this.useToken = !!c.token?.url;
    this.usePoll = !!c.poll?.url;
    this.cfg = {
      token: { ...base.token, ...(c.token ?? {}), headers: { ...(c.token?.headers ?? {}) } },
      initiate: { ...base.initiate, ...(c.initiate ?? {}), headers: { ...(c.initiate?.headers ?? {}) } },
      response: { ...base.response, ...(c.response ?? {}) },
      instructions: c.instructions ?? '',
      poll: { ...base.poll, ...(c.poll ?? {}), headers: { ...(c.poll?.headers ?? {}) } },
      status: { ...base.status, ...(c.status ?? {}) },
      webhook: { ...base.webhook, ...(c.webhook ?? {}) },
    };
  }

  protected typeLabel(t: GatewayType) {
    return ({ STRIPE: 'Stripe', PAYPAL: 'PayPal', CUSTOM: 'Custom integration', IVERI: 'iVeri (EcoCash)', OPPWA: 'OPPWA card widget' } as Record<string, string>)[t] ?? t;
  }

  protected secretLabel(k: string) {
    const labels: Record<string, string> = { secretKey: 'Secret key', webhookSecret: 'Webhook signing secret', clientId: 'Client ID', clientSecret: 'Client secret',
      apiKey: 'API key', merchantId: 'Merchant ID', webhookHash: 'Webhook secret hash', certificateId: 'iVeri Certificate ID',
      applicationId: 'iVeri Application ID', accessToken: 'Access token (Bearer)', entityId: 'Entity ID', webhookKey: 'Webhook decryption key (optional)' };
    return labels[k] ?? k;
  }

  protected currencyHint() { return this.testing()?.currencies?.split(',')[0] || 'store currency'; }

  protected startFrom(p: GatewayPreset) {
    this.presetOpen.set(false);
    this.f = { ...this.blank(), type: p.type, name: p.name, description: p.description, icon: p.icon, requiresPhone: p.requiresPhone, currencies: p.currencies ?? '',
      sortOrder: this.gateways().length };
    this.loadCfg(p.config);
    this.secretList.set([...p.secretNames]);
    this.secretInputs = {};
    this.removedSecrets.clear();
    this.notes.set(p.notes);
    this.docsUrl.set(p.docsUrl);
    this.tab.set('general');
    this.editorOpen.set(true);
  }

  protected edit(g: PaymentGatewayInfo) {
    this.f = { id: g.id, code: g.code, name: g.name, type: g.type, description: g.description ?? '', icon: g.icon ?? 'credit-card', enabled: g.enabled,
      testMode: g.testMode, requiresPhone: g.requiresPhone, availableFor: g.availableFor, currencies: g.currencies ?? '', sortOrder: g.sortOrder,
      webhookUrl: g.webhookUrl, savedSecrets: { ...g.secrets } };
    this.loadCfg(g.config);
    const preset = this.presets().find(p => p.type === g.type && (g.type !== 'CUSTOM' || p.id === 'blank'));
    const names = new Set<string>([...(g.type === 'CUSTOM' ? [] : preset?.secretNames ?? []), ...Object.keys(g.secrets)]);
    if (!names.size) names.add('apiKey');
    this.secretList.set([...names]);
    this.secretInputs = {};
    this.removedSecrets.clear();
    this.notes.set(null);
    this.docsUrl.set(null);
    this.tab.set('general');
    this.editorOpen.set(true);
  }

  protected addSecret() {
    const k = this.newSecret.trim().replace(/[^A-Za-z0-9_]/g, '');
    if (k && !this.secretList().includes(k)) this.secretList.update(l => [...l, k]);
    this.removedSecrets.delete(k);
    this.newSecret = '';
  }

  protected removeSecret(k: string) {
    this.secretList.update(l => l.filter(x => x !== k));
    delete this.secretInputs[k];
    if (this.f.savedSecrets[k]) this.removedSecrets.add(k);
  }

  private buildConfig() {
    if (this.f.type === 'IVERI' || this.f.type === 'OPPWA') {
      const s = { ...this.settings };
      if (s.timeoutSeconds) s.timeoutSeconds = Number(s.timeoutSeconds);
      return s;
    }
    if (this.f.type !== 'CUSTOM') return {};
    const c = JSON.parse(JSON.stringify(this.cfg));
    if (!this.useToken) delete c.token;
    if (!this.usePoll) delete c.poll;
    return c;
  }

  protected save() {
    const secrets: Record<string, string> = {};
    for (const [k, v] of Object.entries(this.secretInputs)) if (v && v.trim()) secrets[k] = v.trim();
    for (const k of this.removedSecrets) secrets[k] = '';
    const body = { name: this.f.name, code: this.f.code || null, type: this.f.type, description: this.f.description, icon: this.f.icon, enabled: this.f.enabled,
      testMode: this.f.testMode, requiresPhone: this.f.requiresPhone, availableFor: this.f.availableFor, currencies: this.f.currencies,
      sortOrder: Number(this.f.sortOrder) || 0, config: this.buildConfig(), secrets };
    this.busy.set(true);
    this.api.save(body, this.f.id ?? undefined).subscribe({
      next: g => {
        this.busy.set(false);
        this.toast.success(this.f.id ? 'Gateway saved' : `${g.name} added — use Test to check it`);
        this.f.id = g.id;
        this.f.code = g.code;
        this.f.webhookUrl = g.webhookUrl;
        this.f.savedSecrets = { ...g.secrets };
        this.secretInputs = {};
        this.removedSecrets.clear();
        this.load();
        this.editorOpen.set(false);
      },
      error: () => this.busy.set(false),
    });
  }

  protected toggle(g: PaymentGatewayInfo) {
    const body = { name: g.name, code: g.code, type: g.type, description: g.description, icon: g.icon, enabled: !g.enabled, testMode: g.testMode,
      requiresPhone: g.requiresPhone, availableFor: g.availableFor, currencies: g.currencies, sortOrder: g.sortOrder, config: g.config, secrets: null };
    this.api.save(body, g.id).subscribe({ next: () => { this.toast.success(g.enabled ? `${g.name} switched off` : `${g.name} is now offered at checkout`); this.load(); },
      error: () => this.load() });
  }

  protected openTest(g: PaymentGatewayInfo) {
    this.testResult.set(null);
    this.test = { amount: 1, email: '', phone: '' };
    this.testing.set(g);
  }

  protected runTest(g: PaymentGatewayInfo) {
    this.busy.set(true);
    this.api.test(g.id, { amount: Number(this.test.amount) || 1, email: this.test.email || null, phone: this.test.phone || null }).subscribe({
      next: r => { this.busy.set(false); this.testResult.set(r); },
      error: () => this.busy.set(false),
    });
  }

  protected remove(g: PaymentGatewayInfo) {
    if (!confirm(`Delete ${g.name}? Its keys are deleted too.`)) return;
    this.api.remove(g.id).subscribe(() => { this.toast.success('Gateway deleted'); this.load(); });
  }

  protected webhookHelp() {
    switch (this.f.type) {
      case 'STRIPE': return 'Subscribe to checkout.session.completed, checkout.session.async_payment_succeeded, checkout.session.async_payment_failed and checkout.session.expired, then paste the signing secret in Keys (webhookSecret).';
      case 'PAYPAL': return 'Optional: subscribe to CHECKOUT.ORDER.APPROVED and PAYMENT.CAPTURE.COMPLETED. Payments are also confirmed when the buyer returns from PayPal.';
      case 'IVERI': return 'Not needed: iVeri answers the EcoCash debit directly (server to server) and the order completes immediately.';
      case 'OPPWA': return 'Optional: in OPPWA add a webhook to this URL and paste its decryption key in Keys (webhookKey). Without it, payments are confirmed when the buyer returns and the status is checked with OPPWA.';
      default: return '';
    }
  }

  /** Shows {{name}} in templates without confusing Angular. */
  protected ph(name: string) { return '{{' + name + '}}'; }

  protected copy(text: string) { navigator.clipboard?.writeText(text).then(() => this.toast.success('Copied')); }
}
