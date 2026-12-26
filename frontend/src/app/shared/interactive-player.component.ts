import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Activity, ActivityResult, ActivityView, GRADED, InteractiveApi, Slide, SlideResult } from '../data/interactive.api';
import { IconComponent } from './icon.component';

/**
 * Plays an interactive activity: one slide at a time, "Check" on each question (graded by the server), then Finish for a score.
 * In preview mode (the builder) it plays the teacher's own draft locally and nothing is recorded.
 */
@Component({
  selector: 'app-interactive-player',
  imports: [FormsModule, DecimalPipe, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <p class="err"><app-icon name="circle-alert" [size]="16" /> {{ error() }}</p> }
    @if (activity(); as a) {
      @if (result(); as r) {
        <div class="ia done">
          <span class="medal" [class.pass]="r.passed">{{ r.passed ? '🏆' : '💪' }}</span>
          <h2>{{ r.passed ? 'Well done!' : 'Keep practising' }}</h2>
          <p class="score" [class.pass]="r.passed">{{ r.scorePercent | number: '1.0-0' }}%</p>
          <p class="muted">{{ r.correct }} of {{ r.total }} correct{{ r.passMark ? ' · pass mark ' + r.passMark + '%' : '' }}{{ preview() ? ' · preview, not recorded' : '' }}</p>
          @if (!r.passed && !preview()) { <p class="small muted">Pass to complete this lesson. You can try as many times as you like.</p> }
          <div class="nav"><button class="btn btn-primary" type="button" (click)="restart()"><app-icon name="rotate-ccw" [size]="16" /> Try again</button></div>
        </div>
      } @else if (!started()) {
        <div class="ia intro">
          <span class="big-ic"><app-icon name="sparkles" [size]="34" /></span>
          <h2>{{ title() }}</h2>
          @if (a.intro) { <p>{{ a.intro }}</p> }
          <p class="muted small">{{ a.slides.length }} slides · {{ gradedCount() }} questions{{ a.passMark ? ' · pass mark ' + a.passMark + '%' : '' }}</p>
          @if (best() !== null) { <p class="small">Your best so far: <strong>{{ best() | number: '1.0-0' }}%</strong>{{ completed() ? ' — completed ✓' : '' }}</p> }
          @if (a.slides.length) { <button class="btn btn-primary btn-lg" type="button" (click)="start()"><app-icon name="play" /> {{ best() !== null ? 'Try again' : 'Start' }}</button> }
          @else { <p class="faint small">The teacher hasn't added any slides yet.</p> }
        </div>
      } @else if (slide(); as s) {
        <div class="ia">
          <div class="bar"><i [style.width.%]="(index() + 1) / a.slides.length * 100"></i></div>
          <span class="faint small">{{ index() + 1 }} / {{ a.slides.length }}</span>
          @if (s.title) { <h2>{{ s.title }}</h2> }
          @if (s.imageUrl) { <img class="pic" [src]="s.imageUrl" alt="" /> }
          @if (videoSrc(); as v) { <iframe class="vid" [src]="v" title="Video" allowfullscreen allow="fullscreen; encrypted-media; picture-in-picture"></iframe> }

          @switch (s.type) {
            @case ('content') { <div class="body">{{ s.body }}</div> }
            @case ('mcq') {
              <p class="q">{{ s.question }} @if (isMulti(s)) { <span class="faint small">(choose all that apply)</span> }</p>
              @for (o of s.options ?? []; track $index) {
                <button type="button" class="opt" [class.sel]="picked(s).includes($index)" [class.right]="isRight(s, $index)" [class.wrong]="isWrong(s, $index)"
                        [disabled]="!!feedback()[s.id]" (click)="pick(s, $index)">
                  <span class="mark">{{ picked(s).includes($index) ? (isMulti(s) ? '☑' : '◉') : (isMulti(s) ? '☐' : '○') }}</span> {{ o.text }}
                </button>
              }
            }
            @case ('truefalse') {
              <p class="q">{{ s.statement }}</p>
              <div class="tf">
                @for (v of [true, false]; track v) {
                  <button type="button" class="opt" [class.sel]="answers()[s.id] === v" [disabled]="!!feedback()[s.id]" (click)="set(s.id, v)">{{ v ? 'True' : 'False' }}</button>
                }
              </div>
            }
            @case ('fillblank') {
              <p class="fill">
                @for (part of fillParts(s); track $index) {
                  @if (part === null) {
                    <input class="input blank" [class.right]="partOk(s, blankIndex(s, $index))" [class.wrong]="partBad(s, blankIndex(s, $index))"
                           [disabled]="!!feedback()[s.id]" [ngModel]="blankValue(s, blankIndex(s, $index))" (ngModelChange)="setBlank(s, blankIndex(s, $index), $event)"
                           [attr.aria-label]="'Blank ' + (blankIndex(s, $index) + 1)" />
                  } @else { <span>{{ part }}</span> }
                }
              </p>
            }
            @case ('match') {
              @if (s.prompt) { <p class="q">{{ s.prompt }}</p> }
              @for (l of lefts(s); track $index) {
                <div class="mrow" [class.right]="partOk(s, $index)" [class.wrong]="partBad(s, $index)">
                  <span>{{ l }}</span>
                  <select class="select" [disabled]="!!feedback()[s.id]" [ngModel]="matchValue(s, $index)" (ngModelChange)="setMatch(s, $index, $event)" [attr.aria-label]="'Match for ' + l">
                    <option value="">Choose…</option>
                    @for (r of rights(s); track r) { <option [value]="r">{{ r }}</option> }
                  </select>
                </div>
              }
            }
            @case ('order') {
              @if (s.prompt) { <p class="q">{{ s.prompt }}</p> }
              @for (it of orderOf(s); track it; let k = $index) {
                <div class="ord" [class.right]="partOk(s, k)" [class.wrong]="partBad(s, k)">
                  <span class="num">{{ k + 1 }}</span><span class="grow">{{ it }}</span>
                  <button class="btn btn-ghost btn-sm" type="button" [disabled]="!!feedback()[s.id] || k === 0" (click)="move(s, k, -1)" aria-label="Move up"><app-icon name="chevron-up" [size]="16" /></button>
                  <button class="btn btn-ghost btn-sm" type="button" [disabled]="!!feedback()[s.id] || k === orderOf(s).length - 1" (click)="move(s, k, 1)" aria-label="Move down"><app-icon name="chevron-down" [size]="16" /></button>
                </div>
              }
            }
            @case ('flashcards') {
              @if (s.cards?.length) {
                <button type="button" class="card-flip" [class.back]="flipped()" (click)="flipped.set(!flipped())">
                  {{ flipped() ? s.cards![cardIndex()].back : s.cards![cardIndex()].front }}
                </button>
                <div class="nav small">
                  <button class="btn btn-ghost btn-sm" type="button" (click)="nextCard(s, -1)" aria-label="Previous card"><app-icon name="chevron-left" /></button>
                  <span class="muted">{{ cardIndex() + 1 }} / {{ s.cards!.length }} · tap the card to flip</span>
                  <button class="btn btn-ghost btn-sm" type="button" (click)="nextCard(s, 1)" aria-label="Next card"><app-icon name="chevron-right" /></button>
                </div>
              }
            }
          }

          @if (feedback()[s.id]; as f) {
            <div class="fb" [class.ok]="f.correct">
              <strong>{{ f.correct ? 'Correct!' : 'Not quite.' }}</strong> {{ f.explanation }}
              @if (!f.correct && answerText(s, f); as at) { <div class="small">Answer: {{ at }}</div> }
            </div>
          }

          <div class="nav">
            <button class="btn btn-ghost" type="button" [disabled]="index() === 0" (click)="go(-1)"><app-icon name="chevron-left" [size]="16" /> Back</button>
            @if (isGraded(s) && !feedback()[s.id]) { <button class="btn btn-outline" type="button" [disabled]="busy()" (click)="check(s)">Check</button> }
            @if (index() < a.slides.length - 1) { <button class="btn btn-primary" type="button" (click)="go(1)">Next <app-icon name="chevron-right" [size]="16" /></button> }
            @else { <button class="btn btn-primary" type="button" [disabled]="busy()" (click)="finish()"><app-icon name="flag" [size]="16" /> Finish</button> }
          </div>
        </div>
      }
    } @else if (!error()) { <div class="skeleton" style="height:260px"></div> }
  `,
  styles: [`
    .ia { display: grid; gap: 12px; padding: 20px; border: 1px solid var(--border); border-radius: 14px; background: var(--surface); }
    .intro, .done { justify-items: center; text-align: center; padding: 32px 20px; }
    .big-ic { width: 64px; height: 64px; border-radius: 50%; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); }
    h2 { margin: 0; font-size: 1.2rem; }
    .bar { height: 6px; background: var(--border); border-radius: 4px; overflow: hidden; } .bar i { display: block; height: 100%; background: var(--primary); transition: width .3s; }
    .pic { max-width: 100%; max-height: 360px; border-radius: 10px; object-fit: contain; }
    .vid { width: 100%; aspect-ratio: 16/9; border: 0; border-radius: 10px; }
    .body { white-space: pre-wrap; line-height: 1.6; }
    .q { font-weight: 600; margin: 0; }
    .opt { display: flex; gap: 10px; align-items: center; width: 100%; text-align: left; padding: 11px 14px; border: 2px solid var(--border); border-radius: 10px; background: var(--surface); cursor: pointer; font: inherit; color: inherit; }
    .opt.sel { border-color: var(--primary); background: var(--primary-soft); }
    .right { border-color: var(--success, #16a34a) !important; background: color-mix(in srgb, var(--success, #16a34a) 10%, transparent) !important; }
    .wrong { border-color: var(--danger, #dc2626) !important; background: color-mix(in srgb, var(--danger, #dc2626) 8%, transparent) !important; }
    .tf { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .fill { line-height: 2.4; margin: 0; } .blank { display: inline-block; width: 140px; padding: 4px 8px; margin: 0 4px; }
    .mrow { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; align-items: center; padding: 6px 8px; border: 2px solid transparent; border-radius: 10px; }
    .ord { display: flex; gap: 8px; align-items: center; padding: 8px 10px; border: 2px solid var(--border); border-radius: 10px; }
    .num { width: 26px; height: 26px; border-radius: 50%; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); font-weight: 700; font-size: .85rem; }
    .grow { flex: 1; }
    .card-flip { min-height: 180px; padding: 24px; border-radius: 14px; border: 0; background: var(--primary-soft); font: inherit; font-size: 1.15rem; cursor: pointer; color: inherit; }
    .card-flip.back { background: color-mix(in srgb, var(--success, #16a34a) 14%, transparent); }
    .fb { padding: 10px 14px; border-radius: 10px; background: color-mix(in srgb, var(--danger, #dc2626) 8%, transparent); }
    .fb.ok { background: color-mix(in srgb, var(--success, #16a34a) 10%, transparent); }
    .nav { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
    .score { font-size: 2.6rem; font-weight: 800; margin: 0; color: var(--danger, #dc2626); } .score.pass { color: var(--success, #16a34a); }
    .medal { font-size: 2.6rem; }
    .err { color: var(--danger, #b91c1c); display: flex; gap: 6px; align-items: center; }
  `],
})
export class InteractivePlayerComponent {
  /** Lesson to load from the server (learner mode). */
  readonly lessonId = input<number | null>(null);
  /** A draft to play locally (builder preview); no server calls, nothing recorded. */
  readonly draft = input<Activity | null>(null);
  readonly lessonTitle = input('');
  readonly completedChange = output<void>();

  private api = inject(InteractiveApi);
  private sanitizer = inject(DomSanitizer);
  protected readonly view = signal<ActivityView | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly started = signal(false);
  protected readonly index = signal(0);
  protected readonly answers = signal<Record<string, unknown>>({});
  protected readonly feedback = signal<Record<string, SlideResult>>({});
  protected readonly result = signal<ActivityResult | null>(null);
  protected readonly busy = signal(false);
  protected readonly flipped = signal(false);
  protected readonly cardIndex = signal(0);
  private startedAt = Date.now();

  protected readonly preview = computed(() => this.draft() !== null);
  protected readonly activity = computed<Activity | null>(() => this.draft() ? this.learnerCopy(this.draft()!) : this.view()?.definition ?? null);
  protected readonly title = computed(() => this.view()?.title ?? this.lessonTitle());
  protected readonly slide = computed<Slide | null>(() => this.activity()?.slides[this.index()] ?? null);
  protected readonly gradedCount = computed(() => (this.activity()?.slides ?? []).filter(s => GRADED.includes(s.type)).length);
  protected readonly best = computed(() => { const a = this.view()?.attempts ?? []; return a.length ? Math.max(...a.map(x => x.scorePercent)) : null; });
  protected readonly completed = computed(() => this.view()?.completed ?? false);
  protected readonly videoSrc = computed<SafeResourceUrl | null>(() => {
    const v = this.slide()?.videoUrl;
    return v && /^https:\/\//.test(v) ? this.sanitizer.bypassSecurityTrustResourceUrl(v) : null;
  });

  constructor() {
    effect(() => {
      const id = this.lessonId();
      if (id && !this.draft()) this.api.get(id).subscribe({ next: v => this.view.set(v), error: e => this.error.set(e?.error?.message ?? 'This activity could not be opened.') });
    });
    effect(() => { if (this.draft()) this.restart(); });
  }

  protected isGraded(s: Slide) { return GRADED.includes(s.type); }
  protected isMulti(s: Slide) { return !!s.multiple; }
  protected picked(s: Slide) { return (this.answers()[s.id] as number[] | undefined) ?? []; }
  protected set(id: string, v: unknown) { this.answers.set({ ...this.answers(), [id]: v }); }
  protected pick(s: Slide, k: number) {
    const cur = this.picked(s);
    this.set(s.id, this.isMulti(s) ? (cur.includes(k) ? cur.filter(x => x !== k) : [...cur, k]) : [k]);
  }
  protected isRight(s: Slide, k: number) { const f = this.feedback()[s.id]; return !!f && Array.isArray(f.correctAnswer) && (f.correctAnswer as number[]).includes(k); }
  protected isWrong(s: Slide, k: number) { const f = this.feedback()[s.id]; return !!f && !f.correct && this.picked(s).includes(k) && !this.isRight(s, k); }

  protected fillParts(s: Slide) { return s.parts ?? []; }
  protected blankIndex(s: Slide, partIdx: number) { return (s.parts ?? []).slice(0, partIdx).filter(p => p === null).length; }
  protected blankValue(s: Slide, i: number) { return ((this.answers()[s.id] as string[] | undefined) ?? [])[i] ?? ''; }
  protected setBlank(s: Slide, i: number, v: string) { const a = [...((this.answers()[s.id] as string[] | undefined) ?? [])]; a[i] = v; this.set(s.id, a); }
  protected partOk(s: Slide, i: number) { const f = this.feedback()[s.id]; return !!f?.parts && f.parts[i] === true; }
  protected partBad(s: Slide, i: number) { const f = this.feedback()[s.id]; return !!f?.parts && f.parts[i] === false; }

  protected lefts(s: Slide) { return s.lefts ?? []; }
  protected rights(s: Slide) { return s.rights ?? []; }
  protected matchValue(s: Slide, i: number) { return ((this.answers()[s.id] as string[] | undefined) ?? [])[i] ?? ''; }
  protected setMatch(s: Slide, i: number, v: string) { const a = [...((this.answers()[s.id] as string[] | undefined) ?? [])]; a[i] = v; this.set(s.id, a); }

  protected orderOf(s: Slide) { return (this.answers()[s.id] as string[] | undefined) ?? s.items ?? []; }
  protected move(s: Slide, k: number, d: number) {
    const a = [...this.orderOf(s)]; const j = k + d; if (j < 0 || j >= a.length) return;
    [a[k], a[j]] = [a[j], a[k]]; this.set(s.id, a);
  }

  protected nextCard(s: Slide, d: number) { const n = s.cards?.length ?? 1; this.cardIndex.set((this.cardIndex() + d + n) % n); this.flipped.set(false); }

  protected answerText(s: Slide, f: SlideResult): string | null {
    const c = f.correctAnswer;
    if (c === null || c === undefined) return null;
    if (s.type === 'mcq') return (c as number[]).map(i => s.options?.[i]?.text).filter(Boolean).join(', ');
    if (s.type === 'truefalse') return c ? 'True' : 'False';
    if (s.type === 'match') return (c as string[]).map((r, i) => `${s.lefts?.[i]} → ${r}`).join('; ');
    if (Array.isArray(c)) return (c as string[]).join(s.type === 'order' ? ' → ' : ', ');
    return null;
  }

  protected start() { this.started.set(true); this.startedAt = Date.now(); }
  protected go(d: number) {
    const n = this.activity()?.slides.length ?? 0;
    this.index.set(Math.max(0, Math.min(n - 1, this.index() + d)));
    this.flipped.set(false); this.cardIndex.set(0);
  }

  protected restart() {
    this.result.set(null); this.feedback.set({}); this.index.set(0); this.flipped.set(false); this.cardIndex.set(0);
    const init: Record<string, unknown> = {};
    for (const s of this.activity()?.slides ?? []) if (s.type === 'order') init[s.id] = [...(s.items ?? [])];
    this.answers.set(init);
    this.started.set(this.preview());
    this.startedAt = Date.now();
  }

  protected check(s: Slide) {
    const ans = s.type === 'order' ? this.orderOf(s) : this.answers()[s.id];
    if (this.preview()) { this.feedback.set({ ...this.feedback(), [s.id]: localGrade(this.draft()!, s.id, ans) }); return; }
    this.busy.set(true);
    this.api.check(this.lessonId()!, s.id, ans ?? null).subscribe({
      next: r => { this.busy.set(false); this.feedback.set({ ...this.feedback(), [s.id]: r }); },
      error: () => this.busy.set(false),
    });
  }

  protected finish() {
    const answers: Record<string, unknown> = { ...this.answers() };
    if (this.preview()) {
      const d = this.draft()!;
      const graded = d.slides.filter(s => GRADED.includes(s.type));
      const results = graded.map(s => localGrade(d, s.id, answers[s.id]));
      const correct = results.filter(r => r.correct).length;
      const pct = graded.length ? Math.round(correct * 100 / graded.length) : 100;
      this.result.set({ scorePercent: pct, correct, total: graded.length, passed: pct >= d.passMark, passMark: d.passMark, recorded: false, slides: results });
      return;
    }
    this.busy.set(true);
    this.api.submit(this.lessonId()!, answers, Math.round((Date.now() - this.startedAt) / 1000)).subscribe({
      next: r => {
        this.busy.set(false);
        this.result.set(r);
        if (r.passed && r.recorded && !this.view()?.completed) this.completedChange.emit();
        this.api.get(this.lessonId()!).subscribe(v => this.view.set(v));
      },
      error: () => this.busy.set(false),
    });
  }

  /** What a learner would receive: no answers, shuffled matching and ordering. */
  private learnerCopy(a: Activity): Activity {
    const shuffle = <T,>(xs: T[]) => { const r = [...xs]; for (let i = r.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [r[i], r[j]] = [r[j], r[i]]; } return r; };
    return { ...a, slides: a.slides.map(s => {
      const c: Slide = { ...s };
      if (s.type === 'mcq') { c.multiple = (s.options ?? []).filter(o => o.correct).length > 1; c.options = (s.options ?? []).map(o => ({ text: o.text })); }
      if (s.type === 'fillblank') {
        const parts: (string | null)[] = []; let last = 0; const re = /\[([^\[\]]{1,120})]/g; let m: RegExpExecArray | null;
        while ((m = re.exec(s.text ?? ''))) { parts.push((s.text ?? '').slice(last, m.index), null); last = m.index + m[0].length; }
        parts.push((s.text ?? '').slice(last)); c.parts = parts;
      }
      if (s.type === 'match') { c.lefts = (s.pairs ?? []).map(p => p.left); c.rights = shuffle((s.pairs ?? []).map(p => p.right)); }
      if (s.type === 'order') c.items = shuffle(s.items ?? []);
      return c;
    }) };
  }
}

/** The same rules as the server, for the builder's preview. */
export function localGrade(a: Activity, slideId: string, ans: unknown): SlideResult {
  const s = a.slides.find(x => x.id === slideId)!;
  const reveal = a.showAnswers;
  const out = (correct: boolean, correctAnswer: unknown, parts: boolean[] | null = null): SlideResult =>
    ({ slideId, correct, explanation: s.explanation ?? '', correctAnswer: reveal ? correctAnswer : null, parts });
  switch (s.type) {
    case 'mcq': {
      const right = (s.options ?? []).map((o, i) => o.correct ? i : -1).filter(i => i >= 0);
      const given = [...((ans as number[]) ?? [])].sort((x, y) => x - y);
      return out(JSON.stringify(given) === JSON.stringify(right), right);
    }
    case 'truefalse': return out(ans === (s.answer ?? true), s.answer ?? true);
    case 'fillblank': {
      const blanks = [...(s.text ?? '').matchAll(/\[([^\[\]]{1,120})]/g)].map(m => m[1].split('|').map(x => x.trim()).filter(Boolean));
      const norm = (x: string) => { const t = (x ?? '').trim().replace(/\s+/g, ' '); return s.caseSensitive ? t : t.toLowerCase(); };
      const parts = blanks.map((alts, i) => alts.some(alt => norm(alt) === norm(((ans as string[]) ?? [])[i] ?? '')));
      return out(parts.length > 0 && parts.every(Boolean), blanks.map(b => b[0]), parts);
    }
    case 'match': {
      const parts = (s.pairs ?? []).map((p, i) => ((ans as string[]) ?? [])[i] === p.right);
      return out(parts.every(Boolean), (s.pairs ?? []).map(p => p.right), parts);
    }
    case 'order': {
      const parts = (s.items ?? []).map((x, i) => ((ans as string[]) ?? [])[i] === x);
      return out(parts.every(Boolean), s.items ?? [], parts);
    }
    default: return out(true, null);
  }
}
