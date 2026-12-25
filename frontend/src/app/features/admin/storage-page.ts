import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ToastService } from '../../core/toast.service';
import { CopyStatus, PlatformApi, StorageProvider, StorageTest, StorageView } from '../../data/platform.api';
import { UI } from '../../shared/ui';

interface Preset {
  id: string; name: string; endpoint: string; region: string; pathStyle: boolean; account?: boolean;
  keysHint: string; publicHint: string; regionHint?: string;
}
const PRESETS: Preset[] = [
  { id: 'aws', name: 'Amazon S3', endpoint: '', region: 'af-south-1', pathStyle: false, regionHint: 'e.g. af-south-1 (Cape Town), eu-west-1',
    keysHint: 'IAM → Users → Security credentials → Create access key. Give the user access to this bucket only.',
    publicHint: 'Optional. A CloudFront domain, or leave empty to use the bucket address. Allow public read for course-thumbnails/ and branding/.' },
  { id: 'r2', name: 'Cloudflare R2', endpoint: 'https://{account}.r2.cloudflarestorage.com', region: 'auto', pathStyle: true, account: true,
    keysHint: 'R2 → Manage R2 API tokens → Create API token with "Object Read & Write" for this bucket.',
    publicHint: 'Required for images: enable the bucket\'s public r2.dev address or connect a custom domain (e.g. https://files.school.ac.zw). R2 has no download fees.' },
  { id: 'b2', name: 'Backblaze B2', endpoint: 'https://s3.{region}.backblazeb2.com', region: 'us-west-004', pathStyle: true, regionHint: 'shown on the bucket page, e.g. us-west-004, eu-central-003',
    keysHint: 'App Keys → Add a New Application Key with read and write access to this bucket. Key ID = access key.',
    publicHint: 'Optional. Make the bucket public, or use a Cloudflare domain in front of it.' },
  { id: 'spaces', name: 'DigitalOcean Spaces', endpoint: 'https://{region}.digitaloceanspaces.com', region: 'fra1', pathStyle: false, regionHint: 'e.g. fra1, ams3, sgp1',
    keysHint: 'API → Spaces Keys → Generate New Key.', publicHint: 'Optional. Enable the Spaces CDN and paste its address.' },
  { id: 'wasabi', name: 'Wasabi', endpoint: 'https://s3.{region}.wasabisys.com', region: 'eu-central-1', pathStyle: true, regionHint: 'e.g. eu-central-1, us-east-1',
    keysHint: 'Access Keys → Create new access key.', publicHint: 'Optional. A public bucket policy or a CDN address.' },
  { id: 'gcs', name: 'Google Cloud Storage', endpoint: 'https://storage.googleapis.com', region: 'auto', pathStyle: true,
    keysHint: 'Cloud Storage → Settings → Interoperability → Create an HMAC key for a service account.',
    publicHint: 'Optional. Leave empty to use storage.googleapis.com/bucket, or use a load-balancer/CDN domain.' },
  { id: 'minio', name: 'MinIO / other S3', endpoint: 'https://', region: 'us-east-1', pathStyle: true,
    keysHint: 'Any S3-compatible service: paste its endpoint, access key and secret key.', publicHint: 'Optional. The address files are publicly readable at.' },
];

/** Admin › File storage: keep files on the platform, or in the school's own S3-compatible bucket (AWS, R2, B2, Spaces, Wasabi, GCS, MinIO). */
@Component({
  selector: 'app-storage-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="File storage" subtitle="Where lesson videos, images, documents and certificates are kept." />

      @if (view(); as v) {
        <div class="card now">
          <app-icon name="hard-drive" [size]="20" />
          <div><span class="muted small">Files are stored in</span><strong>{{ v.current }}</strong></div>
        </div>

        <div class="choices">
          <button type="button" class="choice" [class.on]="provider === 'DEFAULT'" (click)="provider = 'DEFAULT'">
            <app-icon name="server" [size]="22" />
            <strong>Platform storage</strong>
            <span>Nothing to set up. Uses {{ v.platformStorage }}{{ v.platformIsLocal ? ' — fine to start; move to the cloud as videos grow.' : '.' }}</span>
          </button>
          <button type="button" class="choice" [class.on]="provider === 'S3'" (click)="chooseCloud()">
            <app-icon name="cloud" [size]="22" />
            <strong>Our own cloud bucket</strong>
            <span>Your account with AWS, Cloudflare R2, Backblaze, DigitalOcean, Wasabi, Google Cloud or any S3-compatible service.</span>
          </button>
        </div>

        @if (provider === 'S3') {
          <div class="card stack">
            <div class="field"><span class="label">Provider</span>
              <div class="presets">
                @for (p of presets; track p.id) {
                  <button type="button" class="chip" [class.active]="preset?.id === p.id" (click)="pick(p)">{{ p.name }}</button>
                }
              </div></div>
            @if (preset; as p) {
              <div class="grid-2">
                <div class="field"><label for="b">Bucket name</label><input id="b" class="input" [(ngModel)]="bucket" placeholder="zivara-files" autocomplete="off" /></div>
                @if (p.account) {
                  <div class="field"><label for="acc">Account ID</label><input id="acc" class="input" [(ngModel)]="account" (ngModelChange)="buildEndpoint()" placeholder="32-character ID from the R2 overview page" autocomplete="off" /></div>
                } @else if (p.region !== 'auto') {
                  <div class="field"><label for="r">Region</label><input id="r" class="input" [(ngModel)]="region" (ngModelChange)="buildEndpoint()" autocomplete="off" />
                    @if (p.regionHint) { <span class="faint small">{{ p.regionHint }}</span> }</div>
                }
              </div>
              <div class="grid-2">
                <div class="field"><label for="ak">Access key ID</label><input id="ak" class="input" [(ngModel)]="accessKey" autocomplete="off" /></div>
                <div class="field"><label for="sk">Secret access key</label>
                  <input id="sk" class="input" type="password" [(ngModel)]="secretKey" autocomplete="new-password" [placeholder]="v.secretMasked && v.preset === p.id ? 'Saved (' + v.secretMasked + ') — leave empty to keep' : ''" /></div>
              </div>
              <span class="faint small key-hint"><app-icon name="info" [size]="13" /> {{ p.keysHint }}</span>
              <div class="field"><label for="pb">Public address for images <span class="faint">{{ p.id === 'r2' ? '(required)' : '(optional)' }}</span></label>
                <input id="pb" class="input" [(ngModel)]="publicBaseUrl" placeholder="https://files.yourschool.ac.zw" />
                <span class="faint small">{{ p.publicHint }} Videos stay private: students get short-lived links.</span></div>

              <button type="button" class="link small adv-toggle" (click)="advanced.set(!advanced())">{{ advanced() ? 'Hide' : 'Show' }} advanced settings</button>
              @if (advanced()) {
                <div class="grid-2">
                  <div class="field"><label for="ep">Endpoint</label><input id="ep" class="input" [(ngModel)]="endpoint" placeholder="(empty = Amazon S3)" /></div>
                  <div class="field"><label for="kp">Folder inside the bucket <span class="faint">(optional)</span></label><input id="kp" class="input" [(ngModel)]="keyPrefix" placeholder="e.g. hillside" /></div>
                </div>
                <label class="row small" style="gap:8px"><input type="checkbox" [(ngModel)]="pathStyle" /> Path-style addresses (endpoint/bucket/file) — needed by most non-AWS services</label>
                <p class="faint small">Uploading large videos straight from the browser needs the bucket's CORS rules to allow PUT and GET from this site's address.</p>
              }
            }
          </div>
        }

        @if (test(); as t) {
          <div class="result" [class.ok]="t.ok">
            <strong><app-icon [name]="t.ok ? 'circle-check' : 'circle-alert'" [size]="16" /> {{ t.message }}</strong>
            @if (t.steps.length) { <ul>@for (s of t.steps; track $index) { <li>{{ s }}</li> }</ul> }
          </div>
        }

        @if (changing(v)) {
          <label class="row copy-opt"><input type="checkbox" [(ngModel)]="copyExisting" />
            <span>Copy existing files to the new storage <span class="faint small">(recommended — without it, older videos and images stay in the old storage and stop loading)</span></span></label>
        }

        <div class="row" style="gap:8px">
          @if (provider === 'S3') { <button class="btn btn-outline" type="button" (click)="runTest()" [disabled]="busy() || !ready()"><app-icon name="plug" [size]="16" /> Test connection</button> }
          <span class="spacer"></span>
          <button class="btn btn-primary" type="button" (click)="save(v)" [disabled]="busy() || (provider === 'S3' && !ready()) || copy()?.state === 'RUNNING'">
            {{ busy() ? 'Working…' : 'Save' }}</button>
        </div>

        @if (copy(); as c) {
          <div class="card copy">
            <div class="row" style="gap:8px">
              <strong>Copying files</strong>
              <span class="badge" [class.success]="c.state === 'DONE'" [class.warning]="c.state === 'RUNNING' || c.state === 'DONE_WITH_ERRORS'" [class.danger]="c.state === 'FAILED'">{{ copyLabel(c) }}</span>
            </div>
            <span class="small muted">{{ c.from }} → {{ c.to }}</span>
            <app-progress [value]="c.total ? ((c.copied + c.skipped + c.failed) / c.total) * 100 : (c.state === 'RUNNING' ? 0 : 100)" />
            <span class="small">{{ c.copied }} copied · {{ c.skipped }} already there · {{ c.failed }} failed · {{ c.total }} in total</span>
            @if (c.lastError) { <span class="small err">Last problem: {{ c.lastError }}</span> }
          </div>
        }
      } @else { <div class="skeleton" style="height:320px"></div> }
    </div>
  `,
  styles: [`
    .now { display: flex; align-items: center; gap: 12px; margin: 16px 0; padding: 14px 16px; }
    .now div { display: flex; flex-direction: column; }
    .choices { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-bottom: 16px; }
    .choice { display: flex; flex-direction: column; gap: 6px; align-items: flex-start; text-align: left; padding: 16px; border-radius: var(--radius);
      border: 1px solid var(--border); background: var(--surface); color: var(--text); cursor: pointer; font: inherit; }
    .choice span { color: var(--text-muted); font-size: .86rem; line-height: 1.4; }
    .choice.on { border-color: var(--primary); box-shadow: 0 0 0 1px var(--primary); background: var(--primary-soft); }
    .presets { display: flex; flex-wrap: wrap; gap: 8px; }
    .key-hint { display: flex; gap: 6px; align-items: flex-start; margin-top: -6px; }
    .link { background: none; border: 0; padding: 0; color: var(--primary); cursor: pointer; font: inherit; }
    .adv-toggle { align-self: flex-start; }
    .result { margin: 16px 0 0; padding: 12px 14px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); }
    .result.ok { background: var(--success-soft); color: var(--success); }
    .result strong { display: flex; gap: 6px; align-items: center; }
    .result ul { margin: 6px 0 0 22px; padding: 0; color: var(--text); font-size: .86rem; }
    .copy-opt { gap: 10px; align-items: flex-start; margin: 16px 0 0; }
    .row:has(> .btn-primary) { margin-top: 16px; }
    .copy { display: flex; flex-direction: column; gap: 8px; margin-top: 16px; }
    .err { color: var(--danger); overflow-wrap: anywhere; }
    @media (max-width: 760px) { .choices { grid-template-columns: 1fr; } }
  `],
})
export class StoragePage {
  private api = inject(PlatformApi);
  private toast = inject(ToastService);
  protected readonly presets = PRESETS;
  protected readonly view = signal<StorageView | null>(null);
  protected readonly test = signal<StorageTest | null>(null);
  protected readonly copy = signal<CopyStatus | null>(null);
  protected readonly busy = signal(false);
  protected readonly advanced = signal(false);
  private poll?: ReturnType<typeof setInterval>;

  protected provider: StorageProvider = 'DEFAULT';
  protected preset: Preset | null = null;
  protected bucket = '';
  protected region = '';
  protected account = '';
  protected endpoint = '';
  protected accessKey = '';
  protected secretKey = '';
  protected publicBaseUrl = '';
  protected keyPrefix = '';
  protected pathStyle = true;
  protected copyExisting = true;

  constructor() {
    this.load();
    inject(DestroyRef).onDestroy(() => clearInterval(this.poll));
  }

  private load() {
    this.api.storage().subscribe(v => {
      this.view.set(v);
      this.provider = v.provider;
      this.preset = PRESETS.find(p => p.id === v.preset) ?? (v.provider === 'S3' ? PRESETS[PRESETS.length - 1] : null);
      this.bucket = v.bucket ?? '';
      this.region = v.region ?? this.preset?.region ?? '';
      this.endpoint = v.endpoint ?? '';
      this.account = /https:\/\/([^.]+)\.r2\.cloudflarestorage\.com/.exec(v.endpoint ?? '')?.[1] ?? '';
      this.accessKey = v.accessKey ?? '';
      this.secretKey = '';
      this.publicBaseUrl = v.publicBaseUrl ?? '';
      this.keyPrefix = v.keyPrefix ?? '';
      this.pathStyle = v.pathStyle;
      this.copy.set(v.copy);
      if (v.copy?.state === 'RUNNING') this.startPolling();
    });
  }

  protected chooseCloud() {
    this.provider = 'S3';
    if (!this.preset) this.pick(PRESETS[1]);
  }

  protected pick(p: Preset) {
    this.preset = p;
    this.region = p.region;
    this.pathStyle = p.pathStyle;
    this.test.set(null);
    this.buildEndpoint();
  }

  protected buildEndpoint() {
    const p = this.preset;
    if (!p) return;
    this.endpoint = p.endpoint.replace('{region}', this.region.trim() || '{region}').replace('{account}', this.account.trim() || '{account}');
  }

  protected ready() {
    const p = this.preset;
    if (!p || !this.bucket.trim() || !this.accessKey.trim()) return false;
    const v = this.view();
    const hasSecret = !!this.secretKey.trim() || (!!v?.secretMasked && v.preset === p.id);
    if (!hasSecret || /\{(region|account)\}/.test(this.endpoint)) return false;
    return p.id !== 'r2' || !!this.publicBaseUrl.trim();
  }

  protected changing(v: StorageView) {
    if (this.provider !== v.provider) return true;
    return this.provider === 'S3' && (this.bucket !== (v.bucket ?? '') || this.endpoint !== (v.endpoint ?? '') || this.keyPrefix !== (v.keyPrefix ?? ''));
  }

  private body(v: StorageView) {
    const p = this.preset;
    return {
      provider: this.provider, preset: p?.id ?? null, bucket: this.bucket.trim(), region: p?.region === 'auto' ? 'auto' : this.region.trim(),
      endpoint: this.endpoint.trim(), accessKey: this.accessKey.trim(), secretKey: this.secretKey.trim() ? this.secretKey.trim() : null,
      publicBaseUrl: this.publicBaseUrl.trim(), pathStyle: this.pathStyle, keyPrefix: this.keyPrefix.trim(),
      copyExisting: this.changing(v) && this.copyExisting,
    };
  }

  protected runTest() {
    const v = this.view();
    if (!v) return;
    this.busy.set(true);
    this.api.testStorage(this.body(v)).subscribe({ next: t => { this.busy.set(false); this.test.set(t); }, error: () => this.busy.set(false) });
  }

  protected save(v: StorageView) {
    if (this.provider === 'DEFAULT' && v.provider === 'S3' && !confirm('Move back to the platform storage? New files will be saved there.')) return;
    const body = this.body(v);
    this.busy.set(true);
    this.api.saveStorage(body).subscribe({
      next: nv => {
        this.busy.set(false);
        this.test.set(null);
        this.toast.success(body.copyExisting ? 'Saved — copying existing files in the background' : 'Storage saved');
        this.view.set(nv);
        this.copy.set(nv.copy);
        this.secretKey = '';
        if (nv.copy?.state === 'RUNNING') this.startPolling();
      },
      error: () => this.busy.set(false),
    });
  }

  private startPolling() {
    clearInterval(this.poll);
    this.poll = setInterval(() => this.api.copyStatus().subscribe(c => {
      this.copy.set(c);
      if (!c || c.state !== 'RUNNING') clearInterval(this.poll);
    }), 1500);
  }

  protected copyLabel(c: CopyStatus) {
    return ({ RUNNING: 'In progress', DONE: 'Finished', DONE_WITH_ERRORS: 'Finished with problems', FAILED: 'Failed' } as Record<string, string>)[c.state];
  }
}
