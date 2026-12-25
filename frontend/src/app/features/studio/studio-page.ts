import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { HttpClient, HttpEventType } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { API } from '../../core/api.service';
import { Course, Curriculum } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { ContentApi } from '../../data/content.api';
import { UI } from '../../shared/ui';
import { WhiteboardComponent } from './whiteboard.component';
import { RecordingDraft, RecordingStore } from './recording-store';

interface Cue { start: number; end: number; text: string; }
type SpeechCtor = new () => {
  lang: string; continuous: boolean; interimResults: boolean;
  onresult: ((e: { resultIndex: number; results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void) | null;
  onend: (() => void) | null; onerror: ((e: { error: string }) => void) | null;
  start(): void; stop(): void; abort(): void;
};
const NOTES_KEY = 'zivara.studio.notes';

type Source = 'whiteboard' | 'screen' | 'camera';
type Phase = 'idle' | 'countdown' | 'recording' | 'paused' | 'done';
const MAX_UPLOAD_MB = 500;

/**
 * Instructor Studio: a teaching whiteboard plus a recorder for the whiteboard, the screen or the camera,
 * with microphone, camera bubble, pause/resume, preview, download and upload as a lesson video.
 */
@Component({
  selector: 'app-studio-page',
  imports: [FormsModule, WhiteboardComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page studio">
      <app-page-header eyebrow="Teaching" title="Studio" subtitle="Explain on the whiteboard, record your screen or camera, and publish it as a lesson." />

      <div class="layout">
        <div class="board-col">
          <app-whiteboard #board />
          <div class="board-actions">
            <button class="btn btn-outline btn-sm" type="button" (click)="attachOpen.set(true)"><app-icon name="paperclip" [size]="15" /> Attach pages to a lesson</button>
            <button class="btn btn-outline btn-sm" type="button" (click)="notesOpen.set(!notesOpen())"><app-icon name="notebook-pen" [size]="15" /> {{ notesOpen() ? 'Hide' : 'Speaker' }} notes</button>
            <span class="faint small">Tip: press K for the laser pointer; arrow keys or a clicker change pages.</span>
          </div>
          @if (notesOpen()) {
            <div class="card notes">
              <div class="row wrap" style="gap:8px">
                <strong class="row" style="gap:6px"><app-icon name="scroll-text" [size]="16" /> Speaker notes</strong>
                <span class="faint small">Only you see these — they are never recorded{{ source() === 'screen' ? ' (share a window or tab, not this one)' : '' }}.</span>
                <span class="spacer"></span>
                <button class="btn btn-ghost btn-sm" type="button" (click)="prompter.set(!prompter())">{{ prompter() ? 'Edit notes' : 'Teleprompter' }}</button>
              </div>
              @if (prompter()) {
                <div class="prompt" #promptBox [style.font-size.px]="promptSize"><div class="prompt-text">{{ notes() || 'No notes yet.' }}</div></div>
                <div class="row wrap" style="gap:10px">
                  <button class="btn btn-sm" [class.btn-primary]="!scrolling()" [class.btn-outline]="scrolling()" type="button" (click)="toggleScroll()">
                    <app-icon [name]="scrolling() ? 'pause' : 'play'" [size]="14" /> {{ scrolling() ? 'Pause' : 'Scroll' }}</button>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="resetScroll()">Top</button>
                  <label class="small row" style="gap:6px">Speed <input type="range" min="1" max="10" [(ngModel)]="promptSpeed" /></label>
                  <label class="small row" style="gap:6px">Size <input type="range" min="16" max="44" [(ngModel)]="promptSize" /></label>
                </div>
              } @else {
                <textarea class="textarea" rows="6" [ngModel]="notes()" (ngModelChange)="saveNotes($event)" placeholder="Write your script or key points here. Saved on this computer automatically."></textarea>
              }
            </div>
          }
        </div>

        <aside class="card rec">
          @switch (phase()) {
            @case ('done') {
              <h3><app-icon name="circle-check" [size]="18" /> Recording ready</h3>
              <video class="preview" [src]="videoUrl()" controls playsinline></video>
              <div class="small muted">{{ fmt(duration()) }} · {{ sizeMb() }} MB · {{ ext() }}</div>
              @if (sizeMb() > maxMb) { <div class="warn">This file is larger than {{ maxMb }} MB — download it, or record shorter parts.</div> }
              <div class="row wrap" style="gap:8px">
                <button class="btn btn-outline btn-sm" type="button" (click)="download()"><app-icon name="download" [size]="15" /> Download</button>
                <button class="btn btn-ghost btn-sm" type="button" (click)="keepAsDraft()"><app-icon name="save" [size]="15" /> Keep as draft</button>
                <button class="btn btn-ghost btn-sm" type="button" (click)="discard()"><app-icon name="trash-2" [size]="15" /> Discard</button>
              </div>
              @if (transcript() || cues.length) {
                <div class="field"><label for="tr" class="row" style="gap:6px"><app-icon name="captions" [size]="15" /> Transcript <span class="faint small">(edit before publishing)</span></label>
                  <textarea id="tr" class="textarea" rows="4" [ngModel]="transcript()" (ngModelChange)="transcript.set($event)"></textarea></div>
                <div class="row wrap" style="gap:8px">
                  <button class="btn btn-ghost btn-sm" type="button" (click)="downloadVtt()"><app-icon name="download" [size]="14" /> Subtitles (.vtt)</button>
                  <label class="small row" style="gap:6px"><input type="checkbox" [(ngModel)]="withCaptions" /> Publish subtitles</label>
                  @if (target === 'new') { <label class="small row" style="gap:6px"><input type="checkbox" [(ngModel)]="transcriptAsText" /> Show transcript under the video</label> }
                </div>
              }
              <div class="divider"></div>
              <h4>Publish as a lesson video</h4>
              <div class="field"><label for="c">Course</label>
                <select id="c" class="select" [ngModel]="courseId()" (ngModelChange)="pickCourse($event)">
                  <option [ngValue]="null" disabled>Choose a course</option>
                  @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
                </select></div>
              @if (curriculum(); as cur) {
                <div class="seg">
                  <label><input type="radio" name="target" value="new" [(ngModel)]="target" /> New lesson</label>
                  <label><input type="radio" name="target" value="replace" [(ngModel)]="target" /> Replace a lesson's video</label>
                </div>
                @if (target === 'new') {
                  <div class="field"><label for="s">Section</label>
                    <select id="s" class="select" [(ngModel)]="sectionId">
                      @for (s of cur.sections; track s.id) { <option [ngValue]="s.id">{{ s.title }}</option> }
                      <option [ngValue]="-1">+ New section…</option>
                    </select></div>
                  @if (sectionId === -1) { <div class="field"><label for="ns">New section title</label><input id="ns" class="input" [(ngModel)]="newSection" maxlength="150" /></div> }
                  <div class="field"><label for="lt">Lesson title</label><input id="lt" class="input" [(ngModel)]="lessonTitle" maxlength="150" placeholder="e.g. Solving quadratic equations" /></div>
                  <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="preview" /> Free preview</label>
                } @else {
                  <div class="field"><label for="ls">Lesson</label>
                    <select id="ls" class="select" [(ngModel)]="lessonId">
                      @for (s of cur.sections; track s.id) { <optgroup [label]="s.title">@for (l of s.lessons; track l.id) { <option [ngValue]="l.id">{{ l.title }}{{ l.hasVideo ? ' (has video)' : '' }}</option> }</optgroup> }
                    </select></div>
                }
              }
              @if (uploading()) {
                <div class="progress"><span [style.width.%]="progress()"></span></div>
                <span class="small muted">Uploading… {{ progress() }}%</span>
              }
              <button class="btn btn-primary" type="button" (click)="publish()" [disabled]="!canPublish() || uploading()">
                <app-icon name="upload" [size]="16" /> {{ uploading() ? 'Uploading…' : 'Publish video' }}</button>
            }
            @default {
              <h3><app-icon name="video" [size]="18" /> Recorder</h3>
              <div class="field"><span class="label">What to record</span>
                <div class="sources">
                  @for (s of sources; track s.id) {
                    <button type="button" class="src" [class.on]="source() === s.id" (click)="source.set(s.id)" [disabled]="busy()">
                      <app-icon [name]="s.icon" [size]="20" /><strong>{{ s.label }}</strong><span>{{ s.hint }}</span></button>
                  }
                </div></div>
              <label class="opt"><input type="checkbox" [(ngModel)]="useMic" [disabled]="busy()" (change)="micChanged()" /> Microphone</label>
              @if (useMic && micLevel() >= 0) { <div class="meter" aria-label="Microphone level"><span [style.width.%]="micLevel() * 100"></span></div> }
              @if (source() !== 'camera') {
                <label class="opt"><input type="checkbox" [(ngModel)]="useCam" [disabled]="busy()" /> Show my camera
                  <span class="faint small">{{ source() === 'screen' ? '(floating bubble on top of your screen)' : '(bubble in the corner)' }}</span></label>
              }
              @if (source() === 'screen') {
                <label class="opt"><input type="checkbox" [(ngModel)]="systemAudio" [disabled]="busy()" /> Include computer sound <span class="faint small">(when sharing a tab)</span></label>
              }
              @if (speechSupported) {
                <label class="opt"><input type="checkbox" [(ngModel)]="useTranscript" [disabled]="busy()" /> Live transcript &amp; subtitles
                  <select class="select sel-sm" [(ngModel)]="speechLang" [disabled]="busy()" aria-label="Spoken language">
                    <option value="en-GB">English (UK)</option><option value="en-US">English (US)</option><option value="en-ZA">English (S. Africa)</option>
                    <option value="fr-FR">French</option><option value="pt-PT">Portuguese</option><option value="sw-KE">Swahili</option>
                  </select></label>
                @if (useTranscript) { <span class="faint small">Uses the browser's speech service (in Chrome and Edge audio is sent to Google/Microsoft to be transcribed).</span> }
              }
              <div class="field"><label for="q">Quality</label>
                <select id="q" class="select" [(ngModel)]="quality" [disabled]="busy()">
                  <option value="1200000">Standard (smaller files)</option><option value="2500000">High</option><option value="5000000">Very high</option>
                </select></div>

              <div class="clock" [class.live]="phase() === 'recording'">
                @if (phase() === 'countdown') { <span class="count">{{ countdown() }}</span> }
                @else { <span class="dotrec"></span> {{ fmt(elapsed()) }} }
              </div>

              @if (phase() === 'idle') {
                <button class="btn btn-danger btn-lg" type="button" (click)="start()" [disabled]="!supported"><app-icon name="circle" [size]="16" /> Start recording</button>
                @if (!supported) { <div class="warn">Recording needs a recent Chrome, Edge or Firefox on a computer.</div> }
              } @else if (phase() !== 'countdown') {
                <div class="row" style="gap:8px">
                  @if (phase() === 'recording') { <button class="btn btn-outline" type="button" (click)="pause()"><app-icon name="pause" [size]="16" /> Pause</button> }
                  @else { <button class="btn btn-outline" type="button" (click)="resume()"><app-icon name="play" [size]="16" /> Resume</button> }
                  <button class="btn btn-danger" type="button" (click)="stop()"><app-icon name="square" [size]="16" /> Stop</button>
                </div>
              }
              @if (busy() && useTranscript && (liveText() || interim())) {
                <div class="live-cc"><app-icon name="captions" [size]="14" /> {{ liveText() }} <span class="faint">{{ interim() }}</span></div>
              }
              @if (error()) { <div class="err-box">{{ error() }}</div> }
              @if (phase() === 'idle' && drafts().length) {
                <div class="divider"></div>
                <h4><app-icon name="history" [size]="16" /> Drafts on this computer</h4>
                <ul class="drafts">
                  @for (d of drafts(); track d.id) {
                    <li>
                      <div class="d-main"><strong>{{ d.title }}</strong>
                        <span class="faint small">{{ fmt(d.durationSeconds) }} · {{ mb(d.size) }} MB{{ d.status === 'recording' ? ' · recovered after an interruption' : '' }}</span></div>
                      <button class="btn btn-outline btn-sm" type="button" (click)="openDraft(d)">Open</button>
                      <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="deleteDraft(d)" aria-label="Delete draft"><app-icon name="trash-2" [size]="14" /></button>
                    </li>
                  }
                </ul>
                @if (storage(); as st) { <span class="faint small">Browser storage used: {{ st.usedMb }} MB of about {{ st.quotaMb }} MB.</span> }
              }
            }
          }
          <video #camVideo class="hidden-video" muted playsinline></video>
          <canvas #mixCanvas class="hidden-video"></canvas>
        </aside>
      </div>
    </div>

    <app-modal title="Attach whiteboard pages to a lesson" [open]="attachOpen()" (closed)="attachOpen.set(false)" [width]="520">
      @if (attachOpen()) {
        <div class="stack">
          <p class="muted small">Each page is added to the lesson's downloadable resources as a PNG image.</p>
          <div class="field"><label for="ac">Course</label>
            <select id="ac" class="select" [ngModel]="courseId()" (ngModelChange)="pickCourse($event)">
              <option [ngValue]="null" disabled>Choose a course</option>
              @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
            </select></div>
          @if (curriculum(); as cur) {
            <div class="field"><label for="al">Lesson</label>
              <select id="al" class="select" [(ngModel)]="lessonId">
                @for (s of cur.sections; track s.id) { <optgroup [label]="s.title">@for (l of s.lessons; track l.id) { <option [ngValue]="l.id">{{ l.title }}</option> }</optgroup> }
              </select></div>
          }
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-primary" type="button" (click)="attachPages()" [disabled]="!lessonId || attaching()">{{ attaching() ? 'Attaching…' : 'Attach ' + board.pageCount() + ' page(s)' }}</button></div>
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .layout { display: grid; grid-template-columns: minmax(0, 1fr) 340px; gap: 16px; align-items: start; }
    .board-col { display: flex; flex-direction: column; gap: 8px; min-width: 0; }
    .board-actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    .rec { display: flex; flex-direction: column; gap: 12px; position: sticky; top: calc(var(--topbar-h) + 16px); }
    .rec h3, .rec h4 { margin: 0; display: flex; align-items: center; gap: 8px; }
    .sources { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; }
    .src { display: flex; flex-direction: column; align-items: center; gap: 3px; padding: 10px 6px; border-radius: var(--radius-sm); border: 1px solid var(--border);
      background: var(--surface); color: var(--text); cursor: pointer; text-align: center; }
    .src span { font-size: .68rem; color: var(--text-muted); line-height: 1.25; }
    .src.on { border-color: var(--primary); background: var(--primary-soft); box-shadow: 0 0 0 1px var(--primary); }
    .src:disabled { opacity: .6; cursor: default; }
    .opt { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .meter { height: 6px; border-radius: 999px; background: var(--surface-3); overflow: hidden; }
    .meter span { display: block; height: 100%; background: var(--success); transition: width .08s linear; }
    .clock { display: flex; align-items: center; justify-content: center; gap: 10px; font: 700 1.9rem/1 ui-monospace, Consolas, monospace; padding: 10px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .clock .dotrec { width: 12px; height: 12px; border-radius: 50%; background: var(--text-faint); }
    .clock.live .dotrec { background: #ef4444; animation: blink 1s infinite; }
    .count { color: var(--danger); }
    @keyframes blink { 50% { opacity: .25; } }
    .preview { width: 100%; border-radius: var(--radius-sm); background: #000; max-height: 220px; }
    .seg { display: flex; gap: 14px; flex-wrap: wrap; font-size: .9rem; }
    .warn { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--warning-soft); color: var(--warning); font-size: .86rem; }
    .err-box { padding: 10px 12px; border-radius: var(--radius-sm); background: var(--danger-soft); color: var(--danger); font-size: .86rem; }
    .notes { display: flex; flex-direction: column; gap: 10px; padding: 14px; }
    .prompt { height: 220px; overflow-y: auto; background: #0f172a; color: #f8fafc; border-radius: var(--radius-sm); padding: 18px 22px; line-height: 1.5; scroll-behavior: auto; }
    .prompt-text { white-space: pre-wrap; padding-bottom: 180px; }
    .sel-sm { width: auto; padding: 4px 8px; font-size: .82rem; height: auto; }
    .live-cc { padding: 8px 10px; border-radius: var(--radius-sm); background: #0f172a; color: #f8fafc; font-size: .85rem; max-height: 90px; overflow: hidden; display: flex; gap: 6px; }
    .drafts { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
    .drafts li { display: flex; align-items: center; gap: 6px; }
    .d-main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
    .d-main strong { font-size: .86rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .hidden-video { position: fixed; width: 1px; height: 1px; opacity: 0; pointer-events: none; left: -10px; top: -10px; }
    @media (max-width: 1100px) { .layout { grid-template-columns: 1fr; } .rec { position: static; } }
  `],
})
export class StudioPage {
  private http = inject(HttpClient);
  private catalog = inject(CatalogApi);
  private content = inject(ContentApi);
  private toast = inject(ToastService);
  protected readonly board = viewChild.required<WhiteboardComponent>('board');
  private readonly camVideo = viewChild.required<ElementRef<HTMLVideoElement>>('camVideo');
  private readonly mixCanvas = viewChild.required<ElementRef<HTMLCanvasElement>>('mixCanvas');

  protected readonly sources: { id: Source; label: string; icon: string; hint: string }[] = [
    { id: 'whiteboard', label: 'Whiteboard', icon: 'presentation', hint: 'Draw & explain' },
    { id: 'screen', label: 'Screen', icon: 'monitor', hint: 'Slides, apps, tab' },
    { id: 'camera', label: 'Camera', icon: 'camera', hint: 'Talk to camera' },
  ];
  protected readonly maxMb = MAX_UPLOAD_MB;
  protected readonly supported = typeof MediaRecorder !== 'undefined' && !!navigator.mediaDevices;
  protected readonly source = signal<Source>('whiteboard');
  protected readonly phase = signal<Phase>('idle');
  protected readonly countdown = signal(3);
  protected readonly elapsed = signal(0);
  protected readonly duration = signal(0);
  protected readonly micLevel = signal(-1);
  protected readonly error = signal<string | null>(null);
  protected readonly videoUrl = signal<string>('');
  protected readonly sizeMb = signal(0);
  protected readonly ext = signal('webm');
  protected readonly courses = signal<Course[]>([]);
  protected readonly courseId = signal<number | null>(null);
  protected readonly curriculum = signal<Curriculum | null>(null);
  protected readonly uploading = signal(false);
  protected readonly progress = signal(0);
  protected readonly attachOpen = signal(false);
  protected readonly attaching = signal(false);
  protected readonly busy = computed(() => this.phase() !== 'idle');
  // speaker notes / teleprompter
  private readonly promptBox = viewChild<ElementRef<HTMLDivElement>>('promptBox');
  protected readonly notesOpen = signal(false);
  protected readonly prompter = signal(false);
  protected readonly scrolling = signal(false);
  protected readonly notes = signal(localStorage.getItem(NOTES_KEY) ?? '');
  protected promptSpeed = 3;
  protected promptSize = 24;
  private scrollRaf = 0;
  // live transcript
  private readonly Speech: SpeechCtor | undefined = (window as unknown as { SpeechRecognition?: SpeechCtor; webkitSpeechRecognition?: SpeechCtor }).SpeechRecognition
    ?? (window as unknown as { webkitSpeechRecognition?: SpeechCtor }).webkitSpeechRecognition;
  protected readonly speechSupported = !!this.Speech;
  protected useTranscript = false;
  protected speechLang = 'en-GB';
  protected withCaptions = true;
  protected transcriptAsText = true;
  protected readonly transcript = signal('');
  protected readonly liveText = signal('');
  protected readonly interim = signal('');
  protected cues: Cue[] = [];
  private recog?: InstanceType<SpeechCtor>;
  private phraseStart = -1;
  // drafts (IndexedDB)
  private readonly store = new RecordingStore();
  protected readonly drafts = signal<RecordingDraft[]>([]);
  protected readonly storage = signal<{ usedMb: number; quotaMb: number } | null>(null);
  private draftId: string | null = null;
  private chunkCount = 0;
  private mime = 'video/webm';

  protected useMic = true;
  protected useCam = false;
  protected systemAudio = true;
  protected quality = '2500000';
  protected target: 'new' | 'replace' = 'new';
  protected sectionId: number | null = null;
  protected newSection = '';
  protected lessonId: number | null = null;
  protected lessonTitle = '';
  protected preview = false;

  private recorder?: MediaRecorder;
  private chunks: Blob[] = [];
  private blob?: Blob;
  private streams: MediaStream[] = [];
  private audioCtx?: AudioContext;
  private micStream?: MediaStream;
  private meterRaf = 0;
  private mixRaf = 0;
  private timer?: ReturnType<typeof setInterval>;
  private startedAt = 0;
  private pausedTotal = 0;
  private pausedAt = 0;

  constructor() {
    this.catalog.mine(0, 100).subscribe(p => this.courses.set(p.content));
    inject(DestroyRef).onDestroy(() => { this.cleanup(true); cancelAnimationFrame(this.scrollRaf); });
    void this.loadDrafts();
  }

  // ---------------------------------------------------------------- speaker notes
  protected saveNotes(v: string) { this.notes.set(v); localStorage.setItem(NOTES_KEY, v); }
  protected toggleScroll() {
    if (this.scrolling()) { this.scrolling.set(false); cancelAnimationFrame(this.scrollRaf); return; }
    this.scrolling.set(true);
    let carry = 0;
    const step = () => {
      const box = this.promptBox()?.nativeElement;
      if (!box || !this.scrolling()) return;
      carry += this.promptSpeed * 0.25;
      const px = Math.floor(carry);
      if (px) { box.scrollTop += px; carry -= px; }
      if (box.scrollTop + box.clientHeight >= box.scrollHeight - 1) { this.scrolling.set(false); return; }
      this.scrollRaf = requestAnimationFrame(step);
    };
    step();
  }
  protected resetScroll() { const b = this.promptBox()?.nativeElement; if (b) b.scrollTop = 0; }

  // ---------------------------------------------------------------- live transcript (Web Speech API)
  private activeMs() {
    const paused = this.phase() === 'paused' ? performance.now() - this.pausedAt : 0;
    return Math.max(0, performance.now() - this.startedAt - this.pausedTotal - paused);
  }

  private startSpeech() {
    if (!this.useTranscript || !this.Speech) return;
    const rec = new this.Speech();
    rec.lang = this.speechLang;
    rec.continuous = true;
    rec.interimResults = true;
    rec.onresult = e => {
      let interim = '';
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const res = e.results[i];
        const text = res[0].transcript.trim();
        if (this.phraseStart < 0) this.phraseStart = Math.max(0, this.activeMs() - 1200);
        if (res.isFinal) {
          if (text) this.addCue(this.phraseStart, this.activeMs(), text);
          this.phraseStart = -1;
        } else interim += text + ' ';
      }
      this.interim.set(interim.trim());
    };
    rec.onerror = e => { if (e.error === 'not-allowed' || e.error === 'service-not-allowed') { this.useTranscript = false; this.toast.info('Live transcript is not available in this browser.'); } };
    rec.onend = () => { if (this.recog === rec && this.phase() === 'recording') { try { rec.start(); } catch { /* already started */ } } };
    this.recog = rec;
    try { rec.start(); } catch { /* ignore */ }
  }

  private stopSpeech() {
    const r = this.recog;
    this.recog = undefined;
    try { r?.stop(); } catch { /* ignore */ }
    this.interim.set('');
    this.phraseStart = -1;
  }

  /** Splits long phrases into readable subtitle lines (about 12 words), sharing the phrase's time between them. */
  private addCue(start: number, end: number, text: string) {
    const words = text.split(/\s+/);
    const parts: string[] = [];
    for (let i = 0; i < words.length; i += 12) parts.push(words.slice(i, i + 12).join(' '));
    const span = Math.max(end - start, 800 * parts.length);
    parts.forEach((p, i) => this.cues.push({ start: start + (span * i) / parts.length, end: start + (span * (i + 1)) / parts.length, text: p }));
    const all = this.cues.map(c => c.text).join(' ');
    this.transcript.set(all);
    this.liveText.set(all.length > 160 ? '…' + all.slice(-160) : all);
  }

  private buildVtt(): string {
    if (!this.cues.length) return '';
    const t = (ms: number) => {
      const h = Math.floor(ms / 3600000), m = Math.floor(ms / 60000) % 60, s = Math.floor(ms / 1000) % 60, x = Math.floor(ms % 1000);
      return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${String(x).padStart(3, '0')}`;
    };
    return 'WEBVTT\n\n' + this.cues.map((c, i) => `${i + 1}\n${t(c.start)} --> ${t(c.end)}\n${c.text}\n`).join('\n');
  }

  /** If the transcript was edited, the edited words are spread back over the original timings. */
  private finalVtt(): string {
    const edited = this.transcript().trim();
    const original = this.cues.map(c => c.text).join(' ');
    if (!this.cues.length && edited) {
      this.cues = [{ start: 0, end: Math.max(1, this.duration()) * 1000, text: edited }];
    } else if (edited && edited !== original) {
      const words = edited.split(/\s+/), n = this.cues.length;
      const per = Math.ceil(words.length / n);
      this.cues = this.cues.map((c, i) => ({ ...c, text: words.slice(i * per, (i + 1) * per).join(' ') })).filter(c => c.text);
    }
    return this.buildVtt();
  }

  protected downloadVtt() {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([this.finalVtt()], { type: 'text/vtt' }));
    a.download = 'subtitles.vtt';
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  }

  // ---------------------------------------------------------------- drafts
  private async loadDrafts() {
    try {
      this.drafts.set(await this.store.list());
      this.storage.set(await this.store.usage());
    } catch { /* IndexedDB unavailable (private window) */ }
  }

  protected mb(bytes: number) { return Math.round((bytes / 1048576) * 10) / 10; }

  protected async openDraft(d: RecordingDraft) {
    try {
      const blob = await this.store.blob(d.id, d.mime);
      if (!blob.size) { this.toast.info('This draft has no video data.'); return; }
      if (this.videoUrl()) URL.revokeObjectURL(this.videoUrl());
      this.blob = blob;
      this.draftId = d.id;
      this.mime = d.mime;
      this.ext.set(d.ext);
      this.duration.set(d.durationSeconds);
      this.sizeMb.set(this.mb(blob.size));
      this.transcript.set(d.transcript);
      this.cues = d.vtt ? this.parseVtt(d.vtt) : [];
      this.videoUrl.set(URL.createObjectURL(blob));
      if (d.status === 'recording') void this.store.update(d.id, { status: 'ready', size: blob.size });
      if (!this.lessonTitle) this.lessonTitle = d.title;
      this.phase.set('done');
    } catch { this.toast.info('Could not open this draft.'); }
  }

  private parseVtt(vtt: string): Cue[] {
    const ms = (t: string) => { const [h, m, s] = t.split(':'); return ((+h * 60 + +m) * 60 + parseFloat(s)) * 1000; };
    return vtt.split(/\n\n+/).map(b => b.split('\n')).filter(l => l.length >= 3 && l[1].includes('-->'))
      .map(l => { const [a, b] = l[1].split(' --> '); return { start: ms(a), end: ms(b), text: l.slice(2).join(' ') }; });
  }

  protected async deleteDraft(d: RecordingDraft) {
    if (!confirm(`Delete the draft "${d.title}"? This cannot be undone.`)) return;
    await this.store.remove(d.id).catch(() => {});
    void this.loadDrafts();
  }

  // ---------------------------------------------------------------- microphone meter
  protected async micChanged() {
    cancelAnimationFrame(this.meterRaf);
    this.micStream?.getTracks().forEach(t => t.stop());
    this.micStream = undefined;
    this.micLevel.set(-1);
    if (!this.useMic) return;
    try {
      this.micStream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
      const ctx = this.ensureAudio();
      const an = ctx.createAnalyser();
      an.fftSize = 512;
      ctx.createMediaStreamSource(this.micStream).connect(an);
      const data = new Uint8Array(an.fftSize);
      const tick = () => {
        an.getByteTimeDomainData(data);
        let sum = 0;
        for (const v of data) sum += ((v - 128) / 128) ** 2;
        this.micLevel.set(Math.min(1, Math.sqrt(sum / data.length) * 4));
        this.meterRaf = requestAnimationFrame(tick);
      };
      tick();
    } catch {
      this.useMic = false;
      this.error.set('Microphone permission was denied — recording will be silent. Allow the microphone in the browser address bar to add your voice.');
    }
  }

  private ensureAudio(): AudioContext {
    if (!this.audioCtx || this.audioCtx.state === 'closed') this.audioCtx = new AudioContext();
    if (this.audioCtx.state === 'suspended') void this.audioCtx.resume();
    return this.audioCtx;
  }

  // ---------------------------------------------------------------- recording
  protected async start() {
    this.error.set(null);
    if (this.useMic && !this.micStream) await this.micChanged();
    try {
      const video = await this.videoTrack();
      const audioTracks: MediaStreamTrack[] = [];
      const ctx = this.ensureAudio();
      const dest = ctx.createMediaStreamDestination();
      let hasAudio = false;
      if (this.useMic && this.micStream) { ctx.createMediaStreamSource(this.micStream).connect(dest); hasAudio = true; }
      for (const s of this.streams) {
        if (s.getAudioTracks().length && s !== this.micStream) { ctx.createMediaStreamSource(new MediaStream(s.getAudioTracks())).connect(dest); hasAudio = true; }
      }
      if (hasAudio) audioTracks.push(...dest.stream.getAudioTracks());
      const mixed = new MediaStream([video, ...audioTracks]);
      const mime = ['video/mp4;codecs=avc1.42E01E,mp4a.40.2', 'video/mp4', 'video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm']
        .find(t => MediaRecorder.isTypeSupported(t)) ?? '';
      this.ext.set(mime.startsWith('video/mp4') ? 'mp4' : 'webm');
      this.recorder = new MediaRecorder(mixed, { mimeType: mime || undefined, videoBitsPerSecond: Number(this.quality), audioBitsPerSecond: 128000 });
      this.chunks = [];
      this.mime = mime || 'video/webm';
      this.cues = [];
      this.transcript.set('');
      this.liveText.set('');
      this.draftId = crypto.randomUUID();
      this.chunkCount = 0;
      const draftId = this.draftId;
      const title = `${this.sources.find(x => x.id === this.source())?.label} recording · ${new Date().toLocaleString()}`;
      void this.store.begin({ id: draftId, title, status: 'recording', createdAt: Date.now(), mime: this.mime, ext: this.ext(),
        durationSeconds: 0, size: 0, transcript: '', vtt: '' }).catch(() => { this.draftId = null; });
      let size = 0;
      this.recorder.ondataavailable = e => {
        if (!e.data.size) return;
        this.chunks.push(e.data);
        size += e.data.size;
        if (this.draftId === draftId) {
          void this.store.addChunk(draftId, e.data).catch(() => {});
          if (++this.chunkCount % 5 === 0) void this.store.update(draftId, { durationSeconds: this.activeSeconds(), size, transcript: this.transcript(), vtt: this.buildVtt() }).catch(() => {});
        }
      };
      this.recorder.onstop = () => this.finish(mime || 'video/webm');
      video.addEventListener('ended', () => { if (this.recorder?.state !== 'inactive') this.stop(); });   // "Stop sharing" in the browser
      await this.runCountdown();
      this.recorder.start(1000);
      this.startedAt = performance.now();
      this.pausedTotal = 0;
      this.phase.set('recording');
      this.timer = setInterval(() => this.elapsed.set(this.activeSeconds()), 250);
      this.startSpeech();
    } catch (e: unknown) {
      if (this.draftId) { void this.store.remove(this.draftId).catch(() => {}); this.draftId = null; }
      this.cleanup(false);
      this.phase.set('idle');
      const name = (e as { name?: string })?.name;
      this.error.set(name === 'NotAllowedError' ? 'Permission was denied (screen, camera or microphone). Allow it in the browser and try again.'
        : name === 'NotFoundError' ? 'No camera/microphone was found.' : 'Could not start recording: ' + ((e as Error)?.message ?? e));
    }
  }

  private async videoTrack(): Promise<MediaStreamTrack> {
    const src = this.source();
    if (src === 'screen') {
      const display = await navigator.mediaDevices.getDisplayMedia({ video: { frameRate: 30 }, audio: this.systemAudio });
      this.streams.push(display);
      if (this.useCam) await this.floatingCamera();
      return display.getVideoTracks()[0];
    }
    if (src === 'camera') {
      const cam = await navigator.mediaDevices.getUserMedia({ video: { width: 1280, height: 720 } });
      this.streams.push(cam);
      return cam.getVideoTracks()[0];
    }
    // whiteboard
    const boardCanvas = this.board().canvas;
    if (!this.useCam) {
      const s = boardCanvas.captureStream(30);
      this.streams.push(s);
      return s.getVideoTracks()[0];
    }
    const cam = await navigator.mediaDevices.getUserMedia({ video: { width: 640, height: 480 } });
    this.streams.push(cam);
    const v = this.camVideo().nativeElement;
    v.srcObject = cam;
    await v.play();
    const out = this.mixCanvas().nativeElement;
    out.width = 1600;
    out.height = 900;
    const ctx = out.getContext('2d')!;
    const draw = () => {
      ctx.drawImage(boardCanvas, 0, 0, out.width, out.height);
      const d = 220, x = out.width - d - 28, y = out.height - d - 28;
      ctx.save();
      ctx.beginPath(); ctx.arc(x + d / 2, y + d / 2, d / 2, 0, Math.PI * 2); ctx.closePath();
      ctx.shadowColor = 'rgba(0,0,0,.35)'; ctx.shadowBlur = 18; ctx.fillStyle = '#000'; ctx.fill();
      ctx.clip();
      const vw = v.videoWidth || 640, vh = v.videoHeight || 480, side = Math.min(vw, vh);
      ctx.drawImage(v, (vw - side) / 2, (vh - side) / 2, side, side, x, y, d, d);
      ctx.restore();
      ctx.lineWidth = 5; ctx.strokeStyle = '#ffffff';
      ctx.beginPath(); ctx.arc(x + d / 2, y + d / 2, d / 2, 0, Math.PI * 2); ctx.stroke();
      this.mixRaf = requestAnimationFrame(draw);
    };
    draw();
    const s = out.captureStream(30);
    this.streams.push(s);
    return s.getVideoTracks()[0];
  }

  /** Camera in a floating picture-in-picture window: stays on top of other apps, so the screen capture includes it. */
  private async floatingCamera() {
    const cam = await navigator.mediaDevices.getUserMedia({ video: { width: 480, height: 480 } });
    this.streams.push(cam);
    const v = this.camVideo().nativeElement;
    v.srcObject = cam;
    await v.play();
    try { await v.requestPictureInPicture(); }
    catch { this.toast.info('Your browser did not allow the floating camera window; recording without it.'); }
  }

  private runCountdown(): Promise<void> {
    this.phase.set('countdown');
    this.countdown.set(3);
    return new Promise(res => {
      const t = setInterval(() => {
        const n = this.countdown() - 1;
        if (n <= 0) { clearInterval(t); res(); } else this.countdown.set(n);
      }, 1000);
    });
  }

  protected pause() { this.recorder?.pause(); this.pausedAt = performance.now(); this.phase.set('paused'); this.stopSpeech(); }
  protected resume() { this.recorder?.resume(); this.pausedTotal += performance.now() - this.pausedAt; this.phase.set('recording'); this.startSpeech(); }
  protected stop() {
    if (this.phase() === 'paused') this.pausedTotal += performance.now() - this.pausedAt;
    this.duration.set(this.activeSeconds());
    this.stopSpeech();
    if (this.recorder && this.recorder.state !== 'inactive') this.recorder.stop();
  }

  private activeSeconds() {
    const paused = this.phase() === 'paused' ? performance.now() - this.pausedAt : 0;
    return Math.max(0, Math.round((performance.now() - this.startedAt - this.pausedTotal - paused) / 1000));
  }

  private finish(mime: string) {
    clearInterval(this.timer);
    this.blob = new Blob(this.chunks, { type: mime.split(';')[0] });
    this.chunks = [];
    this.videoUrl.set(URL.createObjectURL(this.blob));
    this.sizeMb.set(Math.round((this.blob.size / 1024 / 1024) * 10) / 10);
    this.cleanup(false);
    this.phase.set('done');
    if (!this.lessonTitle) this.lessonTitle = 'Lesson recording ' + new Date().toLocaleDateString();
    if (this.draftId) {
      void this.store.update(this.draftId, { status: 'ready', durationSeconds: this.duration(), size: this.blob.size, transcript: this.transcript(), vtt: this.buildVtt() })
        .then(() => this.loadDrafts()).catch(() => {});
    }
  }

  private cleanup(all: boolean) {
    cancelAnimationFrame(this.mixRaf);
    clearInterval(this.timer);
    this.streams.forEach(s => s.getTracks().forEach(t => t.stop()));
    this.streams = [];
    if (document.pictureInPictureElement) void document.exitPictureInPicture().catch(() => {});
    if (all) {
      this.stopSpeech();
      cancelAnimationFrame(this.meterRaf);
      this.micStream?.getTracks().forEach(t => t.stop());
      void this.audioCtx?.close().catch(() => {});
      if (this.videoUrl()) URL.revokeObjectURL(this.videoUrl());
    }
  }

  protected discard() {
    if (!confirm('Discard this recording? It is also removed from your drafts.')) return;
    if (this.draftId) { void this.store.remove(this.draftId).then(() => this.loadDrafts()).catch(() => {}); this.draftId = null; }
    this.closeRecording();
  }

  /** Back to the recorder; the recording stays in Drafts. */
  protected keepAsDraft() {
    this.toast.success('Saved in Drafts on this computer');
    this.draftId = null;
    this.closeRecording();
    void this.loadDrafts();
  }

  private closeRecording() {
    URL.revokeObjectURL(this.videoUrl());
    this.videoUrl.set('');
    this.blob = undefined;
    this.elapsed.set(0);
    this.phase.set('idle');
  }

  protected download() {
    if (!this.blob) return;
    const a = document.createElement('a');
    a.href = this.videoUrl();
    a.download = `recording-${new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-')}.${this.ext()}`;
    a.click();
  }

  // ---------------------------------------------------------------- publishing
  protected pickCourse(id: number) {
    this.courseId.set(id);
    this.curriculum.set(null);
    this.catalog.curriculum(id).subscribe(c => {
      this.curriculum.set(c);
      this.sectionId = c.sections.at(-1)?.id ?? -1;
      this.lessonId = c.sections.flatMap(s => s.lessons)[0]?.id ?? null;
    });
  }

  protected canPublish() {
    if (!this.blob || !this.courseId() || this.sizeMb() > MAX_UPLOAD_MB) return false;
    if (this.target === 'replace') return !!this.lessonId;
    return !!this.lessonTitle.trim() && (this.sectionId !== -1 || !!this.newSection.trim());
  }

  protected publish() {
    const blob = this.blob!;
    this.uploading.set(true);
    this.progress.set(0);
    const go = (lessonId: number) => {
      const form = new FormData();
      form.append('file', new File([blob], `recording.${this.ext()}`, { type: blob.type }));
      this.http.post(`${API}/lessons/${lessonId}/video?durationSeconds=${this.duration()}`, form, { reportProgress: true, observe: 'events' }).subscribe({
        next: ev => {
          if (ev.type === HttpEventType.UploadProgress && ev.total) this.progress.set(Math.round((ev.loaded / ev.total) * 100));
          if (ev.type === HttpEventType.Response) {
            const done = (msg: string) => {
              this.uploading.set(false);
              this.toast.success(msg);
              this.pickCourse(this.courseId()!);
              if (this.draftId) { void this.store.remove(this.draftId).then(() => this.loadDrafts()).catch(() => {}); this.draftId = null; }
            };
            const vtt = this.withCaptions ? this.finalVtt() : '';
            if (!vtt) { done('Video published to the lesson'); return; }
            this.catalog.uploadCaptions(lessonId, new File([vtt], 'captions.vtt', { type: 'text/vtt' })).subscribe({
              next: () => done('Video and subtitles published to the lesson'),
              error: () => done('Video published, but the subtitles could not be uploaded'),
            });
          }
        },
        error: () => this.uploading.set(false),
      });
    };
    if (this.target === 'replace') { go(this.lessonId!); return; }
    const create = (sectionId: number) => this.catalog.addLesson(sectionId, { title: this.lessonTitle.trim(), type: 'VIDEO',
      content: this.transcriptAsText && this.transcript().trim() ? 'Transcript\n\n' + this.transcript().trim() : null,
      preview: this.preview, durationSeconds: this.duration() }).subscribe({ next: l => go(l.id), error: () => this.uploading.set(false) });
    if (this.sectionId === -1) {
      this.catalog.addSection(this.courseId()!, this.newSection.trim()).subscribe({ next: s => create(s.id), error: () => this.uploading.set(false) });
    } else {
      create(this.sectionId!);
    }
  }

  protected async attachPages() {
    if (!this.lessonId) return;
    this.attaching.set(true);
    try {
      const blobs = await this.board().allPageBlobs();
      for (let i = 0; i < blobs.length; i++) {
        await new Promise<void>((res, rej) => this.content.uploadResource(this.lessonId!, new File([blobs[i]], `Whiteboard page ${i + 1}.png`, { type: 'image/png' }))
          .subscribe({ next: () => res(), error: rej }));
      }
      this.toast.success(`${blobs.length} page(s) attached to the lesson`);
      this.attachOpen.set(false);
    } catch { /* the error toast is shown by the interceptor */ }
    this.attaching.set(false);
  }

  protected fmt(sec: number) {
    const m = Math.floor(sec / 60), s = sec % 60, h = Math.floor(m / 60);
    return (h ? h + ':' + String(m % 60).padStart(2, '0') : String(m).padStart(2, '0')) + ':' + String(s).padStart(2, '0');
  }
}
