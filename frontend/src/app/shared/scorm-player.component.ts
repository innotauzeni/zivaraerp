import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { API, ApiService } from '../core/api.service';
import { storage } from '../core/storage';

interface Launch { version: string; launchUrl: string; cmi: Record<string, string>; learnerId: string; learnerName: string; completed: boolean; status: string | null; canTrack: boolean; }
type Api12 = Record<'LMSInitialize' | 'LMSFinish' | 'LMSGetValue' | 'LMSSetValue' | 'LMSCommit' | 'LMSGetLastError' | 'LMSGetErrorString' | 'LMSGetDiagnostic', (...a: string[]) => string>;
type Api2004 = Record<'Initialize' | 'Terminate' | 'GetValue' | 'SetValue' | 'Commit' | 'GetLastError' | 'GetErrorString' | 'GetDiagnostic', (...a: string[]) => string>;

/**
 * Plays a SCORM 1.2 / 2004 package. Provides the SCORM API (window.API / window.API_1484_11) the package looks for,
 * keeps the learner's data, saves it regularly and when the package finishes, and reports completion.
 */
@Component({
  selector: 'app-scorm-player',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <div class="msg">{{ error() }}</div> }
    @else if (src()) {
      <div class="wrap" [class.full]="full()">
        <iframe [src]="src()" title="Course content" allow="fullscreen; autoplay" allowfullscreen></iframe>
        <div class="bar">
          <span class="small">{{ statusText() }}</span>
          <span class="spacer"></span>
          <button class="btn btn-ghost btn-sm" type="button" (click)="full.set(!full())">{{ full() ? 'Exit full screen' : 'Full screen' }}</button>
        </div>
      </div>
    } @else { <div class="msg">Loading the course…</div> }
  `,
  styles: [`
    .wrap { display: flex; flex-direction: column; border: 1px solid var(--border); border-radius: var(--radius); overflow: hidden; background: #fff; }
    .wrap.full { position: fixed; inset: 0; z-index: 200; border-radius: 0; }
    iframe { width: 100%; height: min(72vh, 760px); border: 0; display: block; background: #fff; }
    .full iframe { height: calc(100vh - 44px); }
    .bar { display: flex; align-items: center; gap: 8px; padding: 6px 12px; background: var(--surface-2); color: var(--text); }
    .spacer { flex: 1; }
    .msg { padding: 40px; text-align: center; border-radius: var(--radius); background: var(--surface-2); color: var(--text-muted); }
  `],
})
export class ScormPlayerComponent {
  readonly lessonId = input.required<number>();
  readonly completed = output<void>();
  private api = inject(ApiService);
  private sanitizer = inject(DomSanitizer);
  protected readonly src = signal<SafeResourceUrl | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly full = signal(false);
  protected readonly statusText = signal('');
  private data: Record<string, string> = {};
  private launch?: Launch;
  private dirty = false;
  private reported = false;
  private timer?: ReturnType<typeof setInterval>;
  private started = Date.now();

  constructor() {
    inject(DestroyRef).onDestroy(() => this.teardown());
  }

  ngOnInit() {
    this.api.get<Launch>(`/lessons/${this.lessonId()}/scorm/launch`, { base: location.origin + API }, true).subscribe({
      next: l => {
        this.launch = l;
        this.reported = l.completed;
        if (l.version === 'xapi' || l.version === 'cmi5') {
          // xAPI / cmi5 content reports straight to Zivara's learning record store; just watch for completion.
          this.statusText.set(l.completed ? 'Status: completed' : 'Status: in progress' + (l.canTrack === false ? ' · preview (progress is not saved)' : ''));
          this.src.set(this.sanitizer.bypassSecurityTrustResourceUrl(API + l.launchUrl));
          if (l.canTrack !== false && !l.completed) this.timer = setInterval(() => this.pollStatus(), 15000);
          return;
        }
        this.setup(l);
        this.src.set(this.sanitizer.bypassSecurityTrustResourceUrl(API + l.launchUrl));
        this.timer = setInterval(() => { if (this.dirty) this.commit(false); }, 30000);
        addEventListener('beforeunload', this.unload);
      },
      error: e => this.error.set(e?.error?.message ?? 'This SCORM lesson could not be opened.'),
    });
  }

  private readonly unload = () => this.commit(true);

  private pollStatus() {
    this.api.get<{ completed: boolean; status: string | null }>(`/lessons/${this.lessonId()}/scorm/status`, undefined, true).subscribe({
      next: s => {
        if (s.completed && !this.reported) { this.reported = true; clearInterval(this.timer); this.statusText.set('Status: completed'); this.completed.emit(); }
      },
    });
  }

  private setup(l: Launch) {
    const v12 = l.version.startsWith('1.2');
    const resume = Object.keys(l.cmi).length > 0;
    this.data = { ...l.cmi };
    const set = (k: string, v: string) => { if (this.data[k] === undefined) this.data[k] = v; };
    if (v12) {
      this.data['cmi.core.student_id'] = l.learnerId;
      this.data['cmi.core.student_name'] = l.learnerName;
      set('cmi.core.lesson_status', 'not attempted');
      this.data['cmi.core.entry'] = resume && this.data['cmi.core.lesson_status'] !== 'completed' ? 'resume' : 'ab-initio';
      this.data['cmi.core.credit'] = 'credit';
      this.data['cmi.core.lesson_mode'] = 'normal';
      set('cmi.core.lesson_location', '');
      set('cmi.core.score.raw', '');
      set('cmi.core.total_time', '0000:00:00');
      set('cmi.suspend_data', '');
      set('cmi.launch_data', '');
    } else {
      this.data['cmi.learner_id'] = l.learnerId;
      this.data['cmi.learner_name'] = l.learnerName;
      this.data['cmi._version'] = '1.0';
      set('cmi.completion_status', 'unknown');
      set('cmi.success_status', 'unknown');
      this.data['cmi.entry'] = resume ? 'resume' : 'ab-initio';
      this.data['cmi.mode'] = 'normal';
      this.data['cmi.credit'] = 'credit';
      set('cmi.location', '');
      set('cmi.suspend_data', '');
      set('cmi.launch_data', '');
      set('cmi.total_time', 'PT0S');
    }
    this.updateStatus();

    let lastError = '0';
    const get = (k: string) => {
      lastError = '0';
      if (k.endsWith('._count')) {
        const prefix = k.slice(0, -'_count'.length);
        const idx = new Set(Object.keys(this.data).filter(x => x.startsWith(prefix)).map(x => x.slice(prefix.length).split('.')[0]));
        return String([...idx].filter(i => /^\d+$/.test(i)).length);
      }
      if (k.endsWith('._children')) return '';
      return this.data[k] ?? '';
    };
    const put = (k: string, v: string) => {
      lastError = '0';
      if (k === 'cmi.core.session_time' || k === 'cmi.session_time') this.data[k] = String(v);
      else this.data[k] = String(v);
      this.dirty = true;
      this.updateStatus();
      return 'true';
    };
    const finish = () => { this.commit(false); return 'true'; };
    const commit = () => { this.commit(false); return 'true'; };
    const err = () => lastError;
    const errText = (c: string) => (c === '0' ? 'No error' : 'General error');

    const w = window as unknown as { API?: Api12; API_1484_11?: Api2004 };
    w.API = { LMSInitialize: () => 'true', LMSFinish: finish, LMSGetValue: get, LMSSetValue: put, LMSCommit: commit,
      LMSGetLastError: err, LMSGetErrorString: errText, LMSGetDiagnostic: errText };
    w.API_1484_11 = { Initialize: () => 'true', Terminate: finish, GetValue: get, SetValue: put, Commit: commit,
      GetLastError: err, GetErrorString: errText, GetDiagnostic: errText };
  }

  private done(): boolean {
    const d = this.data;
    return ['completed', 'passed'].includes(d['cmi.core.lesson_status']) || d['cmi.completion_status'] === 'completed' || d['cmi.success_status'] === 'passed';
  }

  private updateStatus() {
    const d = this.data;
    const s = d['cmi.core.lesson_status'] ?? (d['cmi.success_status'] !== 'unknown' ? d['cmi.success_status'] : d['cmi.completion_status']);
    const score = d['cmi.core.score.raw'] || d['cmi.score.raw'];
    this.statusText.set(`Status: ${s || 'not started'}${score ? ' · score ' + score : ''}${this.launch?.canTrack === false ? ' · preview (progress is not saved)' : ''}`);
  }

  private commit(leaving: boolean) {
    if (!this.launch || !this.launch.canTrack) return;
    this.dirty = false;
    const body = JSON.stringify({ cmi: this.data });
    const headers: Record<string, string> = { 'Content-Type': 'application/json', 'X-Tenant-Host': location.host };
    const token = storage.get('access_token');
    if (token) headers['Authorization'] = 'Bearer ' + token;
    fetch(`${API}/lessons/${this.lessonId()}/scorm/commit`, { method: 'POST', headers, body, keepalive: leaving && body.length < 60000 })
      .then(r => r.ok ? r.json() : null)
      .then(r => { if (r?.completed && !this.reported) { this.reported = true; this.completed.emit(); } })
      .catch(() => { this.dirty = true; });
    if (!this.reported && this.done() && leaving) this.reported = true;
  }

  private teardown() {
    clearInterval(this.timer);
    removeEventListener('beforeunload', this.unload);
    if (this.dirty && this.launch && !this.launch.version.match(/^(xapi|cmi5)$/)) this.commit(true);
    const w = window as unknown as { API?: unknown; API_1484_11?: unknown };
    delete w.API;
    delete w.API_1484_11;
    void this.started;
  }
}
