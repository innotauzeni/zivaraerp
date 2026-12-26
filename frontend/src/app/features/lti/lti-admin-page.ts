import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ToastService } from '../../core/toast.service';
import { LtiApi, LtiConfig, LtiLink, LtiPlatform, LtiPlatformRequest, LtiTool, LtiToolRequest, XapiForwarding, XapiRow } from '../../data/lti.api';
import { UI } from '../../shared/ui';

type Tab = 'lms' | 'tools' | 'xapi' | 'grades';

const emptyPlatform = (): LtiPlatformRequest => ({ name: '', issuer: '', clientId: '', deploymentIds: '', authLoginUrl: '', authTokenUrl: '', jwksUrl: '', active: true });
const emptyTool = (): LtiToolRequest => ({ name: '', loginUrl: '', launchUrl: '', redirectUris: '', jwksUrl: '', customParams: '', sendEmail: true, active: true });

/** Moodle presets: fill the LMS URLs from just the site address. */
const LMS_PRESETS: { id: string; name: string; build: (site: string) => Partial<LtiPlatformRequest> }[] = [
  { id: 'moodle', name: 'Moodle', build: s => ({ issuer: s, authLoginUrl: s + '/mod/lti/auth.php', authTokenUrl: s + '/mod/lti/token.php', jwksUrl: s + '/mod/lti/certs.php' }) },
  { id: 'canvas', name: 'Canvas (Instructure cloud)', build: () => ({ issuer: 'https://canvas.instructure.com', authLoginUrl: 'https://sso.canvaslms.com/api/lti/authorize_redirect', authTokenUrl: 'https://sso.canvaslms.com/login/oauth2/token', jwksUrl: 'https://sso.canvaslms.com/api/lti/security/jwks' }) },
  { id: 'blackboard', name: 'Blackboard Learn', build: () => ({ issuer: 'https://blackboard.com', authLoginUrl: 'https://developer.blackboard.com/api/v1/gateway/oidcauth', authTokenUrl: 'https://developer.blackboard.com/api/v1/gateway/oauth2/jwttoken', jwksUrl: '' }) },
  { id: 'brightspace', name: 'D2L Brightspace', build: s => ({ issuer: s, authLoginUrl: s + '/d2l/lti/authenticate', authTokenUrl: 'https://auth.brightspace.com/core/connect/token', jwksUrl: s + '/d2l/.well-known/jwks' }) },
  { id: 'other', name: 'Other LMS', build: () => ({}) },
];

@Component({
  selector: 'app-lti-admin-page',
  imports: [FormsModule, DatePipe, DecimalPipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Integrations" title="LMS, LTI & xAPI" subtitle="Connect Moodle, Canvas, Blackboard or Brightspace, launch outside tools from lessons, and keep learning records." />

      <div class="tabs">
        <button type="button" class="tab" [class.active]="tab() === 'lms'" (click)="tab.set('lms')"><app-icon name="link" [size]="16" /> LMS connections</button>
        <button type="button" class="tab" [class.active]="tab() === 'tools'" (click)="tab.set('tools')"><app-icon name="puzzle" [size]="16" /> External tools</button>
        <button type="button" class="tab" [class.active]="tab() === 'xapi'" (click)="tab.set('xapi'); loadXapi()"><app-icon name="activity" [size]="16" /> Learning records (xAPI)</button>
        <button type="button" class="tab" [class.active]="tab() === 'grades'" (click)="tab.set('grades'); loadLinks()"><app-icon name="graduation-cap" [size]="16" /> Grade return</button>
      </div>

      @if (tab() === 'lms') {
        <div class="card stack">
          <h3>Step 1 — add Zivara as a tool in your LMS</h3>
          <p class="muted small">In Moodle: Site administration → Plugins → External tool → Manage tools → <em>configure a tool manually</em>. Choose <strong>LTI 1.3</strong>, public key type <strong>Keyset URL</strong>, and turn on Deep Linking and "Use this service for grade sync".</p>
          @if (config(); as c) {
            <div class="urls">
              @for (u of [['Tool URL', c.toolLaunchUrl], ['Initiate login URL', c.toolLoginUrl], ['Redirection URI(s)', c.toolRedirectUrl], ['Deep Linking URL', c.toolDeepLinkUrl], ['Public keyset (JWKS) URL', c.jwksUrl]]; track u[0]) {
                <div class="url"><span class="label">{{ u[0] }}</span><code>{{ u[1] }}</code><button class="btn btn-ghost btn-sm" type="button" (click)="copy(u[1])"><app-icon name="copy" [size]="14" /></button></div>
              }
            </div>
            <p class="faint small">Your LMS must be able to reach these addresses. On a laptop they only work for an LMS on the same machine; in production use your public https address.</p>
          }
        </div>

        <div class="card stack">
          <div class="row-between">
            <h3>Step 2 — tell Zivara about the LMS</h3>
            @if (!platformForm) { <button class="btn btn-primary" type="button" (click)="editPlatform(null)"><app-icon name="plus" /> Add LMS</button> }
          </div>
          @if (platformForm; as f) {
            <div class="presets">
              @for (p of presets; track p.id) { <button type="button" class="chip" [class.active]="preset === p.id" (click)="preset = p.id; applyPreset()">{{ p.name }}</button> }
            </div>
            @if (preset === 'moodle' || preset === 'brightspace') {
              <div class="field"><label for="site">LMS site address</label><input id="site" class="input" [(ngModel)]="site" (ngModelChange)="applyPreset()" placeholder="https://moodle.myschool.ac.zw" /></div>
            }
            <div class="grid-2">
              <div class="field"><label for="pn">Name</label><input id="pn" class="input" [(ngModel)]="f.name" placeholder="School Moodle" /></div>
              <div class="field"><label for="pc">Client ID <span class="faint">(the LMS shows it after you save the tool)</span></label><input id="pc" class="input" [(ngModel)]="f.clientId" /></div>
              <div class="field"><label for="pi">Platform ID (issuer)</label><input id="pi" class="input" [(ngModel)]="f.issuer" /></div>
              <div class="field"><label for="pd">Deployment ID(s) <span class="faint">(comma-separated; blank = any)</span></label><input id="pd" class="input" [(ngModel)]="f.deploymentIds" /></div>
              <div class="field"><label for="pa">Authentication request URL</label><input id="pa" class="input" [(ngModel)]="f.authLoginUrl" /></div>
              <div class="field"><label for="pt">Access token URL <span class="faint">(for grade return)</span></label><input id="pt" class="input" [(ngModel)]="f.authTokenUrl" /></div>
              <div class="field"><label for="pj">Public keyset URL</label><input id="pj" class="input" [(ngModel)]="f.jwksUrl" /></div>
              <label class="check"><input type="checkbox" [(ngModel)]="f.active" /> Active</label>
            </div>
            <div class="actions">
              <button class="btn btn-ghost" type="button" (click)="platformForm = null">Cancel</button>
              <button class="btn btn-primary" type="button" (click)="savePlatform()"><app-icon name="save" /> Save</button>
            </div>
          }
          @for (p of platforms(); track p.id) {
            <div class="item">
              <app-icon name="school" [size]="20" />
              <div class="grow"><strong>{{ p.name }}</strong> @if (!p.active) { <span class="badge">off</span> }
                <div class="faint small">{{ p.issuer }} · client {{ p.clientId }}{{ p.lastLaunchAt ? ' · last launch ' + (p.lastLaunchAt | date: 'medium') : ' · not used yet' }}</div></div>
              <button class="btn btn-ghost btn-sm" type="button" (click)="editPlatform(p)">Edit</button>
              <button class="btn btn-ghost btn-sm danger" type="button" (click)="deletePlatform(p)">Remove</button>
            </div>
          } @empty { @if (!platformForm) { <p class="muted small">No LMS connected yet.</p> } }
          <p class="faint small">Learners who open Zivara from the LMS are signed in automatically (an account is created on first launch) and enrolled in the course the link points to. Their progress and exam marks go back to the LMS gradebook.</p>
        </div>
      }

      @if (tab() === 'tools') {
        <div class="card stack">
          <div class="row-between">
            <h3>Outside tools teachers can add as lessons</h3>
            @if (!toolForm) { <button class="btn btn-primary" type="button" (click)="editTool(null)"><app-icon name="plus" /> Add tool</button> }
          </div>
          <p class="muted small">Any LTI 1.3 tool works: Turnitin, H5P.com, Labster, publisher content and more. Register it here, then teachers choose it when they add an <strong>LTI tool</strong> lesson.</p>
          @if (config(); as c) {
            <details><summary class="small">Details to give the tool provider</summary>
              <div class="urls">
                @for (u of [['Platform ID (issuer)', c.platformIssuer], ['Authorization URL', c.platformAuthUrl], ['Public keyset (JWKS) URL', c.platformJwksUrl]]; track u[0]) {
                  <div class="url"><span class="label">{{ u[0] }}</span><code>{{ u[1] }}</code><button class="btn btn-ghost btn-sm" type="button" (click)="copy(u[1])"><app-icon name="copy" [size]="14" /></button></div>
                }
              </div>
              <p class="faint small">The client ID and deployment ID appear on each tool after you save it.</p>
            </details>
          }
          @if (toolForm; as f) {
            <div class="grid-2">
              <div class="field"><label for="tn">Name</label><input id="tn" class="input" [(ngModel)]="f.name" placeholder="Turnitin" /></div>
              <div class="field"><label for="tl">Login initiation URL</label><input id="tl" class="input" [(ngModel)]="f.loginUrl" /></div>
              <div class="field"><label for="tu">Launch (target link) URL</label><input id="tu" class="input" [(ngModel)]="f.launchUrl" /></div>
              <div class="field"><label for="tr">Redirect URI(s) <span class="faint">(one per line; blank = launch URL)</span></label><textarea id="tr" class="textarea" rows="2" [(ngModel)]="f.redirectUris"></textarea></div>
              <div class="field"><label for="tc">Custom parameters <span class="faint">(key=value, one per line)</span></label><textarea id="tc" class="textarea" rows="2" [(ngModel)]="f.customParams"></textarea></div>
              <div class="stack">
                <label class="check"><input type="checkbox" [(ngModel)]="f.sendEmail" /> Share learner name and email with the tool</label>
                <label class="check"><input type="checkbox" [(ngModel)]="f.active" /> Active</label>
              </div>
            </div>
            <div class="actions">
              <button class="btn btn-ghost" type="button" (click)="toolForm = null">Cancel</button>
              <button class="btn btn-primary" type="button" (click)="saveTool()"><app-icon name="save" /> Save</button>
            </div>
          }
          @for (t of tools(); track t.id) {
            <div class="item">
              <app-icon name="puzzle" [size]="20" />
              <div class="grow"><strong>{{ t.name }}</strong> @if (!t.active) { <span class="badge">off</span> }
                <div class="faint small">Client ID <code>{{ t.clientId }}</code> · Deployment ID <code>{{ t.deploymentId }}</code></div>
                <div class="faint small truncate">{{ t.launchUrl }}</div></div>
              <button class="btn btn-ghost btn-sm" type="button" (click)="copy(t.clientId)" title="Copy client ID"><app-icon name="copy" [size]="14" /></button>
              <button class="btn btn-ghost btn-sm" type="button" (click)="editTool(t)">Edit</button>
              <button class="btn btn-ghost btn-sm danger" type="button" (click)="deleteTool(t)">Remove</button>
            </div>
          } @empty { @if (!toolForm) { <p class="muted small">No tools registered yet.</p> } }
        </div>
      }

      @if (tab() === 'xapi') {
        <div class="card stack">
          <h3>Built-in learning record store</h3>
          <p class="muted small">xAPI (Tin Can) and cmi5 packages uploaded as SCORM lessons report here automatically, and Zivara records its own events (lesson completed, quiz and exam results). Endpoint: <code>{{ config()?.xapiEndpoint }}</code></p>
        </div>
        <div class="card stack">
          <h3>Also send records to another LRS</h3>
          <p class="muted small">For example Learning Locker, Watershed, Veracity or SCORM Cloud. Zivara's own events are forwarded as they happen.</p>
          <div class="grid-2">
            <div class="field"><label for="xe">LRS endpoint</label><input id="xe" class="input" [(ngModel)]="fw.endpoint" placeholder="https://lrs.example.com/data/xAPI" /></div>
            <div class="field"><label for="xu">Key / username</label><input id="xu" class="input" [(ngModel)]="fw.username" autocomplete="off" /></div>
            <div class="field"><label for="xp">Secret / password</label><input id="xp" class="input" type="password" [(ngModel)]="fw.password" autocomplete="new-password" [placeholder]="forwarding()?.hasPassword ? 'Saved — leave blank to keep' : ''" /></div>
            <label class="check"><input type="checkbox" [(ngModel)]="fw.enabled" /> Forward statements</label>
          </div>
          @if (forwarding(); as f) {
            <p class="faint small">{{ f.sentTotal | number }} sent so far.{{ f.lastError ? ' Last error: ' + f.lastError : '' }}</p>
          }
          <div class="actions"><button class="btn btn-primary" type="button" (click)="saveForwarding()"><app-icon name="save" /> Save</button></div>
        </div>
        <div class="card">
          <h3>Recent statements</h3>
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>When</th><th>Learner</th><th>Did</th><th>What</th><th>Result</th><th>From</th></tr></thead>
              <tbody>
                @for (s of statements(); track s.id) {
                  <tr>
                    <td class="nowrap small">{{ s.storedAt | date: 'short' }}</td>
                    <td>{{ s.userName ?? '—' }}</td>
                    <td>{{ s.verb }}</td>
                    <td class="truncate">{{ s.object }}</td>
                    <td>{{ s.scoreScaled !== null ? (s.scoreScaled * 100 | number: '1.0-0') + '%' : '' }} {{ s.success === true ? 'passed' : s.success === false ? 'failed' : '' }}</td>
                    <td><span class="badge">{{ s.source === 'CONTENT' ? 'content' : 'Zivara' }}</span></td>
                  </tr>
                } @empty { <tr><td colspan="6" class="muted">No statements yet.</td></tr> }
              </tbody>
            </table>
          </div>
        </div>
      }

      @if (tab() === 'grades') {
        <div class="card">
          <h3>Grades sent back to LMSs</h3>
          <p class="muted small">Each row is a learner who opened Zivara from an LMS. Their course progress (and exam marks) are sent to the LMS gradebook out of 100.</p>
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>LMS</th><th>Learner</th><th>Course</th><th>Last score</th><th>Sent</th><th>Problem</th></tr></thead>
              <tbody>
                @for (l of links(); track l.id) {
                  <tr>
                    <td>{{ l.platform }}</td>
                    <td>{{ l.userName }}<div class="faint small">{{ l.email }}</div></td>
                    <td>{{ l.course ?? '—' }}</td>
                    <td>{{ l.lastScore !== null ? (l.lastScore | number: '1.0-0') + ' / 100' : '—' }}</td>
                    <td class="small">{{ l.lastSentAt ? (l.lastSentAt | date: 'short') : 'not yet' }}</td>
                    <td class="small danger-text">{{ l.lastError ?? '' }}</td>
                  </tr>
                } @empty { <tr><td colspan="6" class="muted">No LMS launches yet.</td></tr> }
              </tbody>
            </table>
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .stack { display: grid; gap: 12px; }
    .card { margin-bottom: 16px; }
    h3 { margin: 0; font-size: 1.05rem; }
    .tabs { margin-bottom: 16px; flex-wrap: wrap; }
    .urls { display: grid; gap: 6px; }
    .url { display: grid; grid-template-columns: 200px 1fr auto; gap: 8px; align-items: center; }
    .url code { overflow-wrap: anywhere; background: var(--surface-2, #f4f4f8); padding: 4px 8px; border-radius: 6px; font-size: 0.85rem; }
    .grid-2 { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 12px; }
    .presets { display: flex; flex-wrap: wrap; gap: 6px; }
    .row-between { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
    .item { display: flex; gap: 12px; align-items: center; padding: 10px 0; border-top: 1px solid var(--border); }
    .grow { flex: 1; min-width: 0; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; }
    .check { display: flex; gap: 8px; align-items: center; }
    .danger, .danger-text { color: var(--danger, #b91c1c); }
    .nowrap { white-space: nowrap; }
    @media (max-width: 700px) { .url { grid-template-columns: 1fr auto; } .url .label { grid-column: 1 / -1; } }
  `],
})
export class LtiAdminPage {
  private api = inject(LtiApi);
  private toast = inject(ToastService);
  protected readonly tab = signal<Tab>('lms');
  protected readonly config = signal<LtiConfig | null>(null);
  protected readonly platforms = signal<LtiPlatform[]>([]);
  protected readonly tools = signal<LtiTool[]>([]);
  protected readonly links = signal<LtiLink[]>([]);
  protected readonly statements = signal<XapiRow[]>([]);
  protected readonly forwarding = signal<XapiForwarding | null>(null);
  protected readonly presets = LMS_PRESETS;
  protected platformForm: LtiPlatformRequest | null = null;
  private platformId: number | null = null;
  protected preset = 'moodle';
  protected site = '';
  protected toolForm: LtiToolRequest | null = null;
  private toolId: number | null = null;
  protected fw = { enabled: false, endpoint: '', username: '', password: '' };

  constructor() {
    this.api.config().subscribe(c => this.config.set(c));
    this.loadPlatforms();
    this.loadTools();
  }

  private loadPlatforms() { this.api.platforms().subscribe(p => this.platforms.set(p)); }
  private loadTools() { this.api.tools().subscribe(t => this.tools.set(t)); }
  protected loadLinks() { this.api.links().subscribe(l => this.links.set(l)); }
  protected loadXapi() {
    this.api.forwarding().subscribe(f => { this.forwarding.set(f); this.fw = { enabled: f.enabled, endpoint: f.endpoint ?? '', username: f.username ?? '', password: '' }; });
    this.api.statements().subscribe(s => this.statements.set(s));
  }

  protected copy(text: string) {
    navigator.clipboard?.writeText(text).then(() => this.toast.success('Copied'));
  }

  protected editPlatform(p: LtiPlatform | null) {
    this.platformId = p?.id ?? null;
    this.preset = p ? 'other' : 'moodle';
    this.site = '';
    this.platformForm = p
      ? { name: p.name, issuer: p.issuer, clientId: p.clientId, deploymentIds: p.deploymentIds ?? '', authLoginUrl: p.authLoginUrl, authTokenUrl: p.authTokenUrl ?? '', jwksUrl: p.jwksUrl, active: p.active }
      : emptyPlatform();
  }

  protected applyPreset() {
    if (!this.platformForm) return;
    const site = this.site.trim().replace(/\/+$/, '');
    const p = LMS_PRESETS.find(x => x.id === this.preset)!;
    if ((this.preset === 'moodle' || this.preset === 'brightspace') && !site) return;
    Object.assign(this.platformForm, p.build(site));
    if (!this.platformForm.name && this.preset !== 'other') this.platformForm.name = p.name;
  }

  protected savePlatform() {
    this.api.savePlatform(this.platformId, this.platformForm!).subscribe(() => {
      this.toast.success('LMS saved');
      this.platformForm = null;
      this.loadPlatforms();
    });
  }

  protected deletePlatform(p: LtiPlatform) {
    if (!confirm(`Remove ${p.name}? Learners will no longer be able to open Zivara from it.`)) return;
    this.api.deletePlatform(p.id).subscribe(() => { this.toast.success('Removed'); this.loadPlatforms(); });
  }

  protected editTool(t: LtiTool | null) {
    this.toolId = t?.id ?? null;
    this.toolForm = t
      ? { name: t.name, loginUrl: t.loginUrl, launchUrl: t.launchUrl, redirectUris: t.redirectUris ?? '', jwksUrl: t.jwksUrl ?? '', customParams: t.customParams ?? '', sendEmail: t.sendEmail, active: t.active }
      : emptyTool();
  }

  protected saveTool() {
    this.api.saveTool(this.toolId, this.toolForm!).subscribe(t => {
      this.toast.success(`Saved — client ID ${t.clientId}`);
      this.toolForm = null;
      this.loadTools();
    });
  }

  protected deleteTool(t: LtiTool) {
    if (!confirm(`Remove ${t.name}? Lessons that use it will stop working.`)) return;
    this.api.deleteTool(t.id).subscribe(() => { this.toast.success('Removed'); this.loadTools(); });
  }

  protected saveForwarding() {
    this.api.saveForwarding({ ...this.fw, password: this.fw.password || null }).subscribe(f => {
      this.forwarding.set(f);
      this.fw.password = '';
      this.toast.success(f.enabled ? 'Forwarding on' : 'Saved');
    });
  }
}
