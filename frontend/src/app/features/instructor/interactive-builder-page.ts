import { ChangeDetectionStrategy, ChangeDetectorRef, Component, HostListener, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ToastService } from '../../core/toast.service';
import { Activity, GRADED, InteractiveApi, Slide, SlideType } from '../../data/interactive.api';
import { InteractivePlayerComponent } from '../../shared/interactive-player.component';
import { toEmbedUrl } from '../../shared/embed-url';
import { UI } from '../../shared/ui';

interface TypeInfo { type: SlideType; label: string; icon: string; hint: string; }
const TYPES: TypeInfo[] = [
  { type: 'content', label: 'Content', icon: 'file-text', hint: 'Explain something: text, a picture or a video' },
  { type: 'mcq', label: 'Multiple choice', icon: 'list-checks', hint: 'One or more correct answers' },
  { type: 'truefalse', label: 'True or false', icon: 'circle-check', hint: 'A quick statement check' },
  { type: 'fillblank', label: 'Fill in the blanks', icon: 'text-cursor-input', hint: 'Type the missing words' },
  { type: 'match', label: 'Matching', icon: 'git-compare', hint: 'Pair terms with meanings' },
  { type: 'order', label: 'Put in order', icon: 'list-ordered', hint: 'Steps, dates or a process' },
  { type: 'flashcards', label: 'Flashcards', icon: 'layers', hint: 'Revise: flip to see the answer' },
];

const uid = () => Math.random().toString(36).slice(2, 10);

function blankSlide(type: SlideType): Slide {
  switch (type) {
    case 'content': return { id: uid(), type, title: '', body: '' };
    case 'mcq': return { id: uid(), type, question: '', options: [{ text: '', correct: true }, { text: '', correct: false }, { text: '', correct: false }], explanation: '' };
    case 'truefalse': return { id: uid(), type, statement: '', answer: true, explanation: '' };
    case 'fillblank': return { id: uid(), type, text: '', caseSensitive: false, explanation: '' };
    case 'match': return { id: uid(), type, prompt: 'Match each item with its pair.', pairs: [{ left: '', right: '' }, { left: '', right: '' }, { left: '', right: '' }], explanation: '' };
    case 'order': return { id: uid(), type, prompt: 'Put these in the right order.', items: ['', '', ''], explanation: '' };
    case 'flashcards': return { id: uid(), type, title: '', cards: [{ front: '', back: '' }, { front: '', back: '' }] };
  }
}

const TEMPLATES: { name: string; hint: string; build: () => Slide[] }[] = [
  { name: 'Quick quiz', hint: 'Five questions to check understanding', build: () => [blankSlide('mcq'), blankSlide('mcq'), blankSlide('truefalse'), blankSlide('fillblank'), blankSlide('mcq')] },
  { name: 'Teach, then check', hint: 'Explain a topic, then test it', build: () => [blankSlide('content'), blankSlide('content'), blankSlide('mcq'), blankSlide('truefalse'), blankSlide('order')] },
  { name: 'Vocabulary', hint: 'Flashcards, then matching and blanks', build: () => [blankSlide('flashcards'), blankSlide('match'), blankSlide('fillblank')] },
];

/** Build an interactive activity: slides with text, pictures and video, plus self-marking questions. */
@Component({
  selector: 'app-interactive-builder-page',
  imports: [FormsModule, RouterLink, InteractivePlayerComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Interactive activity" [title]="title() || 'Activity builder'" subtitle="Build slides and questions that mark themselves. Learners pass to complete the lesson.">
        @if (courseId()) { <a class="btn btn-ghost" [routerLink]="['/instructor/courses', courseId()]"><app-icon name="chevron-left" [size]="16" /> Back to course</a> }
        <button class="btn btn-outline" type="button" (click)="togglePreview()"><app-icon [name]="previewing() ? 'pencil' : 'eye'" [size]="16" /> {{ previewing() ? 'Edit' : 'Preview' }}</button>
        <button class="btn btn-outline" type="button" (click)="exportScorm()" [disabled]="dirty() || !act.slides.length" title="Download as a SCORM 1.2 package for Moodle and other LMSs"><app-icon name="package" [size]="16" /> SCORM</button>
        <button class="btn btn-primary" type="button" (click)="save()" [disabled]="saving()"><app-icon name="save" [size]="16" /> {{ saving() ? 'Saving…' : dirty() ? 'Save' : 'Saved' }}</button>
      </app-page-header>

      @if (loaded()) {
        @if (previewing()) {
          <div class="preview">
            <p class="faint small"><app-icon name="eye" [size]="14" /> Preview: this is what learners see. Nothing is recorded.</p>
            <app-interactive-player [draft]="snapshot()" [lessonTitle]="title()" />
          </div>
        } @else {
          <div class="builder">
            <aside class="card side">
              <div class="settings">
                <div class="field"><label for="pm">Pass mark</label>
                  <div class="row" style="gap:6px"><input id="pm" class="input" type="number" min="0" max="100" [(ngModel)]="act.passMark" (ngModelChange)="touch()" style="width:80px" /> %</div></div>
                <label class="row small" style="gap:6px"><input type="checkbox" [(ngModel)]="act.showAnswers" (ngModelChange)="touch()" /> Show correct answers after checking</label>
              </div>
              <div class="slides">
                @for (s of act.slides; track s.id; let i = $index) {
                  <div class="srow" [class.on]="sel() === i" [class.bad]="!!problem(s)" (click)="sel.set(i)" (keydown.enter)="sel.set(i)" tabindex="0" role="button">
                    <span class="n">{{ i + 1 }}</span>
                    <app-icon [name]="info(s.type).icon" [size]="15" />
                    <span class="sname truncate">{{ label(s) }}</span>
                    @if (problem(s)) { <app-icon name="circle-alert" [size]="14" class="warn" /> }
                  </div>
                } @empty { <p class="muted small" style="padding:8px">No slides yet.</p> }
              </div>
              <div class="add">
                <span class="label small">Add a slide</span>
                <div class="types">
                  @for (t of types; track t.type) {
                    <button type="button" class="tbtn" (click)="add(t.type)" [title]="t.hint"><app-icon [name]="t.icon" [size]="16" /> {{ t.label }}</button>
                  }
                </div>
                <button class="btn btn-ghost btn-sm" type="button" (click)="importOpen.set(true)"><app-icon name="clipboard-list" [size]="15" /> Paste questions</button>
              </div>
            </aside>

            <section class="main">
              @if (!act.slides.length) {
                <div class="card start">
                  <h3>Start from a template, or add slides on the left</h3>
                  <div class="tpls">
                    @for (t of templates; track t.name) {
                      <button type="button" class="card tpl" (click)="useTemplate(t.build)"><strong>{{ t.name }}</strong><span class="muted small">{{ t.hint }}</span></button>
                    }
                  </div>
                  <div class="field"><label for="intro">Introduction learners see first (optional)</label>
                    <textarea id="intro" class="textarea" rows="2" [(ngModel)]="act.intro" (ngModelChange)="touch()" maxlength="2000" placeholder="e.g. Ten questions on photosynthesis. You need 70% to pass."></textarea></div>
                </div>
              } @else if (current(); as s) {
                <div class="card editor">
                  <div class="ehead">
                    <span class="badge primary"><app-icon [name]="info(s.type).icon" [size]="13" /> {{ info(s.type).label }}</span>
                    <span class="spacer"></span>
                    <button class="btn btn-ghost btn-sm" type="button" [disabled]="sel() === 0" (click)="move(-1)" aria-label="Move slide up"><app-icon name="chevron-up" [size]="16" /></button>
                    <button class="btn btn-ghost btn-sm" type="button" [disabled]="sel() === act.slides.length - 1" (click)="move(1)" aria-label="Move slide down"><app-icon name="chevron-down" [size]="16" /></button>
                    <button class="btn btn-ghost btn-sm" type="button" (click)="duplicate()" title="Duplicate"><app-icon name="copy" [size]="15" /></button>
                    <button class="btn btn-ghost btn-sm danger" type="button" (click)="remove()" title="Delete"><app-icon name="trash" [size]="15" /></button>
                  </div>
                  @if (problem(s); as p) { <p class="warnbox small"><app-icon name="circle-alert" [size]="14" /> {{ p }}</p> }

                  @switch (s.type) {
                    @case ('content') {
                      <div class="field"><label>Heading</label><input class="input" [(ngModel)]="s.title" (ngModelChange)="touch()" maxlength="200" /></div>
                      <div class="field"><label>Text</label><textarea class="textarea" rows="8" [(ngModel)]="s.body" (ngModelChange)="touch()" maxlength="20000"></textarea></div>
                    }
                    @case ('mcq') {
                      <div class="field"><label>Question</label><textarea class="textarea" rows="2" [(ngModel)]="s.question" (ngModelChange)="touch()" maxlength="1000"></textarea></div>
                      <span class="label small">Answers: tick every correct one</span>
                      @for (o of s.options; track $index; let k = $index) {
                        <div class="line">
                          <input type="checkbox" [(ngModel)]="o.correct" (ngModelChange)="touch()" [attr.aria-label]="'Answer ' + (k + 1) + ' is correct'" />
                          <input class="input" [(ngModel)]="o.text" (ngModelChange)="touch()" maxlength="300" [placeholder]="'Answer ' + (k + 1)" />
                          <button class="btn btn-ghost btn-sm" type="button" (click)="s.options!.splice(k, 1); touch()" [disabled]="s.options!.length <= 2" aria-label="Remove answer"><app-icon name="x" [size]="14" /></button>
                        </div>
                      }
                      @if (s.options!.length < 10) { <button class="btn btn-ghost btn-sm" type="button" (click)="s.options!.push({ text: '', correct: false }); touch()"><app-icon name="plus" [size]="14" /> Add answer</button> }
                    }
                    @case ('truefalse') {
                      <div class="field"><label>Statement</label><textarea class="textarea" rows="2" [(ngModel)]="s.statement" (ngModelChange)="touch()" maxlength="1000"></textarea></div>
                      <div class="row" style="gap:16px"><span class="label small">The statement is</span>
                        <label class="row" style="gap:6px"><input type="radio" [name]="'tf' + s.id" [value]="true" [(ngModel)]="s.answer" (ngModelChange)="touch()" /> True</label>
                        <label class="row" style="gap:6px"><input type="radio" [name]="'tf' + s.id" [value]="false" [(ngModel)]="s.answer" (ngModelChange)="touch()" /> False</label></div>
                    }
                    @case ('fillblank') {
                      <div class="field"><label>Sentence: put the missing words in [square brackets]</label>
                        <textarea class="textarea" rows="3" [(ngModel)]="s.text" (ngModelChange)="touch()" maxlength="3000" placeholder="The capital of Zimbabwe is [Harare]. Water boils at [100|one hundred] °C."></textarea>
                        <span class="faint small">Accept other spellings with | inside the brackets, e.g. [colour|color].</span></div>
                      <label class="row small" style="gap:6px"><input type="checkbox" [(ngModel)]="s.caseSensitive" (ngModelChange)="touch()" /> Capital letters must match</label>
                    }
                    @case ('match') {
                      <div class="field"><label>Instruction</label><input class="input" [(ngModel)]="s.prompt" (ngModelChange)="touch()" maxlength="500" /></div>
                      @for (p of s.pairs; track $index; let k = $index) {
                        <div class="line"><input class="input" [(ngModel)]="p.left" (ngModelChange)="touch()" maxlength="300" placeholder="Term" />
                          <app-icon name="arrow-right" [size]="14" class="faint" />
                          <input class="input" [(ngModel)]="p.right" (ngModelChange)="touch()" maxlength="300" placeholder="Matches with" />
                          <button class="btn btn-ghost btn-sm" type="button" (click)="s.pairs!.splice(k, 1); touch()" [disabled]="s.pairs!.length <= 2" aria-label="Remove pair"><app-icon name="x" [size]="14" /></button></div>
                      }
                      @if (s.pairs!.length < 12) { <button class="btn btn-ghost btn-sm" type="button" (click)="s.pairs!.push({ left: '', right: '' }); touch()"><app-icon name="plus" [size]="14" /> Add pair</button> }
                    }
                    @case ('order') {
                      <div class="field"><label>Instruction</label><input class="input" [(ngModel)]="s.prompt" (ngModelChange)="touch()" maxlength="500" /></div>
                      <span class="label small">Steps in the correct order (learners get them shuffled)</span>
                      @for (it of s.items; track $index; let k = $index) {
                        <div class="line"><span class="n">{{ k + 1 }}</span><input class="input" [ngModel]="it" (ngModelChange)="setItem(s, k, $event)" maxlength="300" />
                          <button class="btn btn-ghost btn-sm" type="button" (click)="s.items!.splice(k, 1); touch()" [disabled]="s.items!.length <= 2" aria-label="Remove step"><app-icon name="x" [size]="14" /></button></div>
                      }
                      @if (s.items!.length < 12) { <button class="btn btn-ghost btn-sm" type="button" (click)="s.items!.push(''); touch()"><app-icon name="plus" [size]="14" /> Add step</button> }
                    }
                    @case ('flashcards') {
                      <div class="field"><label>Heading</label><input class="input" [(ngModel)]="s.title" (ngModelChange)="touch()" maxlength="200" /></div>
                      @for (c of s.cards; track $index; let k = $index) {
                        <div class="line"><input class="input" [(ngModel)]="c.front" (ngModelChange)="touch()" maxlength="500" placeholder="Front" />
                          <input class="input" [(ngModel)]="c.back" (ngModelChange)="touch()" maxlength="1000" placeholder="Back" />
                          <button class="btn btn-ghost btn-sm" type="button" (click)="s.cards!.splice(k, 1); touch()" [disabled]="s.cards!.length <= 1" aria-label="Remove card"><app-icon name="x" [size]="14" /></button></div>
                      }
                      @if (s.cards!.length < 50) { <button class="btn btn-ghost btn-sm" type="button" (click)="s.cards!.push({ front: '', back: '' }); touch()"><app-icon name="plus" [size]="14" /> Add card</button> }
                    }
                  }

                  <details class="extras" [open]="!!(s.imageUrl || s.videoUrl || s.explanation)">
                    <summary class="small">Picture, video{{ isGraded(s) ? ' and explanation' : '' }}</summary>
                    <div class="grid2">
                      <div class="field"><label>Picture</label>
                        @if (s.imageUrl) { <div class="imgrow"><img [src]="s.imageUrl" alt="" /><button class="btn btn-ghost btn-sm" type="button" (click)="clearImage(s)">Remove</button></div> }
                        @else { <label class="btn btn-outline btn-sm upl"><app-icon name="upload" [size]="14" /> {{ uploading() ? 'Uploading…' : 'Upload a picture' }}
                          <input type="file" accept="image/png,image/jpeg,image/webp" hidden (change)="upload(s, $event)" /></label> }
                      </div>
                      <div class="field"><label>Video link (YouTube, Vimeo, Google Drive…)</label>
                        <input class="input" [ngModel]="s.videoUrl" (change)="setVideo(s, $any($event.target).value)" placeholder="Paste a link" /></div>
                    </div>
                    @if (isGraded(s)) {
                      <div class="field"><label>Explanation shown after checking</label><textarea class="textarea" rows="2" [(ngModel)]="s.explanation" (ngModelChange)="touch()" maxlength="2000" placeholder="Why this is the answer"></textarea></div>
                    }
                  </details>
                </div>
              }
            </section>
          </div>
        }
      } @else { <div class="skeleton" style="height:400px"></div> }
    </div>

    <app-modal title="Paste questions" [open]="importOpen()" (closed)="importOpen.set(false)" [width]="620">
      <div class="stack">
        <p class="small muted">Type or paste questions from Word. Leave an empty line between questions. Put <strong>*</strong> in front of correct answers. Start a line with <strong>True:</strong> or <strong>False:</strong> for true/false.</p>
        <textarea class="textarea mono" rows="12" [(ngModel)]="importText" [placeholder]="importExample"></textarea>
        <div class="row"><span class="faint small">{{ parsed().length }} question(s) found</span><span class="spacer"></span>
          <button class="btn btn-ghost" type="button" (click)="importOpen.set(false)">Cancel</button>
          <button class="btn btn-primary" type="button" [disabled]="!parsed().length" (click)="doImport()">Add {{ parsed().length }} question(s)</button></div>
      </div>
    </app-modal>
  `,
  styles: [`
    .builder { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 16px; align-items: start; }
    .side { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; padding: 14px !important; min-width: 0; position: sticky; top: 76px; max-height: calc(100vh - 96px); overflow-y: auto; overflow-x: hidden; }
    .settings { display: grid; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--border); }
    .slides { display: grid; grid-template-columns: minmax(0, 1fr); gap: 4px; }
    .srow { min-width: 0; display: flex; gap: 8px; align-items: center; padding: 8px; border-radius: 8px; cursor: pointer; border: 1px solid transparent; }
    .srow:hover { background: var(--surface-2, #f4f4f8); } .srow.on { border-color: var(--primary); background: var(--primary-soft); }
    .srow.bad .sname { color: var(--warning, #b45309); }
    .n { font-size: .75rem; font-weight: 700; color: var(--text-muted); min-width: 18px; text-align: center; }
    .sname { flex: 1; min-width: 0; font-size: .9rem; } .warn { color: var(--warning, #b45309); }
    .add { display: grid; grid-template-columns: minmax(0, 1fr); gap: 8px; padding-top: 10px; border-top: 1px solid var(--border); }
    .types { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px; }
    .tbtn { display: flex; gap: 6px; align-items: center; padding: 8px; border: 1px solid var(--border); border-radius: 8px; background: var(--surface); font: inherit; font-size: .82rem; cursor: pointer; color: inherit; text-align: left; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .tbtn:hover { border-color: var(--primary); }
    .editor, .start { display: grid; gap: 12px; }
    .ehead { display: flex; gap: 4px; align-items: center; } .spacer { flex: 1; }
    .line { display: flex; gap: 8px; align-items: center; } .line .input { flex: 1; }
    .tpls { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 10px; }
    .tpl { display: grid; gap: 4px; text-align: left; cursor: pointer; border: 2px solid transparent; font: inherit; color: inherit; }
    .tpl:hover { border-color: var(--primary); }
    .extras { border-top: 1px solid var(--border); padding-top: 10px; } .extras summary { cursor: pointer; color: var(--text-muted); }
    .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-top: 10px; }
    .imgrow { display: flex; gap: 8px; align-items: center; } .imgrow img { max-height: 80px; border-radius: 8px; }
    .upl { cursor: pointer; width: fit-content; }
    .warnbox { display: flex; gap: 6px; align-items: center; margin: 0; padding: 8px 10px; border-radius: 8px; background: color-mix(in srgb, var(--warning, #b45309) 10%, transparent); color: var(--warning, #b45309); }
    .preview { max-width: 820px; margin: 0 auto; }
    .mono { font-family: ui-monospace, monospace; font-size: .85rem; }
    .stack { display: grid; gap: 10px; }
    .danger { color: var(--danger, #b91c1c); }
    @media (max-width: 900px) { .builder { grid-template-columns: 1fr; } .side { position: static; max-height: none; } .grid2 { grid-template-columns: 1fr; } }
  `],
})
export class InteractiveBuilderPage {
  private api = inject(InteractiveApi);
  private toast = inject(ToastService);
  private cdr = inject(ChangeDetectorRef);
  private lessonId = Number(inject(ActivatedRoute).snapshot.paramMap.get('lessonId'));
  protected readonly types = TYPES;
  protected readonly templates = TEMPLATES;
  protected readonly loaded = signal(false);
  protected readonly title = signal('');
  protected readonly courseId = signal<number | null>(null);
  protected readonly sel = signal(0);
  protected readonly dirty = signal(false);
  protected readonly saving = signal(false);
  protected readonly uploading = signal(false);
  protected readonly previewing = signal(false);
  protected readonly snapshot = signal<Activity | null>(null);
  protected readonly importOpen = signal(false);
  protected act: Activity = { passMark: 70, showAnswers: true, intro: '', slides: [] };
  protected importText = '';
  protected readonly importExample = 'What is the capital of Zimbabwe?\n*Harare\nBulawayo\nMutare\n\nWhich of these are prime numbers?\n*2\n*3\n4\n\nTrue: Water boils at 100 °C at sea level.';

  constructor() {
    this.api.get(this.lessonId).subscribe(v => {
      this.act = structuredClone(v.definition);
      this.act.slides ??= [];
      this.title.set(v.title);
      this.courseId.set(v.courseId);
      this.loaded.set(true);
    });
  }

  @HostListener('window:beforeunload', ['$event'])
  protected unload(e: BeforeUnloadEvent) { if (this.dirty()) e.preventDefault(); }

  protected current(): Slide | null { return this.act.slides[this.sel()] ?? null; }
  protected info(t: SlideType) { return TYPES.find(x => x.type === t)!; }
  protected isGraded(s: Slide) { return GRADED.includes(s.type); }
  protected touch() { this.dirty.set(true); }
  protected setItem(s: Slide, k: number, v: string) { s.items![k] = v; this.touch(); }
  protected clearImage(s: Slide) { s.imageUrl = ''; s.imageKey = ''; this.touch(); }

  protected label(s: Slide) {
    const t = s.type === 'mcq' ? s.question : s.type === 'truefalse' ? s.statement : s.type === 'fillblank' ? s.text?.replace(/\[[^\]]*]/g, '___')
      : s.type === 'match' || s.type === 'order' ? s.prompt : s.title || s.body;
    return (t ?? '').trim() || this.info(s.type).label;
  }

  /** The same checks as the server, shown while editing so nothing surprises the teacher on save. */
  protected problem(s: Slide): string | null {
    switch (s.type) {
      case 'content': return !s.title?.trim() && !s.body?.trim() && !s.imageUrl && !s.videoUrl ? 'Add a heading, text, picture or video' : null;
      case 'mcq': {
        const filled = (s.options ?? []).filter(o => o.text.trim());
        if (!s.question?.trim()) return 'Write the question';
        if (filled.length < 2) return 'Give at least two answers';
        return filled.some(o => o.correct) ? null : 'Tick the correct answer';
      }
      case 'truefalse': return s.statement?.trim() ? null : 'Write the statement';
      case 'fillblank': return /\[[^\[\]]+]/.test(s.text ?? '') ? null : 'Put at least one missing word in [square brackets]';
      case 'match': {
        const p = (s.pairs ?? []).filter(x => x.left.trim() || x.right.trim());
        if (p.length < 2) return 'Add at least two pairs';
        if (p.some(x => !x.left.trim() || !x.right.trim())) return 'Fill in both sides of every pair';
        return new Set(p.map(x => x.right.trim())).size === p.length ? null : 'Each right-hand answer must be different';
      }
      case 'order': {
        const i = (s.items ?? []).filter(x => x.trim());
        if (i.length < 2) return 'Add at least two steps';
        return new Set(i).size === i.length ? null : 'Each step must be different';
      }
      case 'flashcards': return (s.cards ?? []).some(c => c.front.trim() || c.back.trim()) ? null : 'Add at least one card';
    }
  }

  protected add(t: SlideType) { this.act.slides.push(blankSlide(t)); this.sel.set(this.act.slides.length - 1); this.touch(); }
  protected useTemplate(build: () => Slide[]) { this.act.slides = build(); this.sel.set(0); this.touch(); }
  protected move(d: number) {
    const i = this.sel(), j = i + d, a = this.act.slides;
    if (j < 0 || j >= a.length) return;
    [a[i], a[j]] = [a[j], a[i]]; this.sel.set(j); this.touch();
  }
  protected duplicate() { const s = structuredClone(this.current()!); s.id = uid(); this.act.slides.splice(this.sel() + 1, 0, s); this.sel.set(this.sel() + 1); this.touch(); }
  protected remove() {
    if (!confirm('Delete this slide?')) return;
    this.act.slides.splice(this.sel(), 1); this.sel.set(Math.max(0, Math.min(this.sel(), this.act.slides.length - 1))); this.touch();
  }

  protected setVideo(s: Slide, v: string) {
    if (!v.trim()) { s.videoUrl = ''; this.touch(); return; }
    const e = toEmbedUrl(v);
    if (!e) { this.toast.error('Paste an https:// link'); return; }
    s.videoUrl = e.url; this.touch(); this.cdr.markForCheck();
    if (e.changed && e.provider) this.toast.success(`${e.provider} link converted for embedding`);
  }

  protected upload(s: Slide, ev: Event) {
    const f = (ev.target as HTMLInputElement).files?.[0];
    if (!f) return;
    this.uploading.set(true);
    this.api.uploadImage(this.lessonId, f).subscribe({
      next: r => { s.imageUrl = r.url; s.imageKey = r.key; this.uploading.set(false); this.touch(); this.cdr.markForCheck(); },
      error: () => this.uploading.set(false),
    });
  }

  protected togglePreview() {
    if (!this.previewing()) {
      const bad = this.act.slides.findIndex(s => this.problem(s));
      if (bad >= 0) { this.sel.set(bad); this.toast.info(`Slide ${bad + 1}: ${this.problem(this.act.slides[bad])}`); return; }
      this.snapshot.set(this.clean());
    }
    this.previewing.set(!this.previewing());
  }

  protected save() {
    const bad = this.act.slides.findIndex(s => this.problem(s));
    if (bad >= 0) { this.previewing.set(false); this.sel.set(bad); this.toast.error(`Slide ${bad + 1}: ${this.problem(this.act.slides[bad])}`); return; }
    if (!this.act.slides.length) { this.toast.error('Add at least one slide'); return; }
    this.saving.set(true);
    this.api.save(this.lessonId, this.clean()).subscribe({
      next: v => { this.act = structuredClone(v.definition); this.saving.set(false); this.dirty.set(false); this.toast.success('Activity saved'); this.cdr.markForCheck(); },
      error: () => this.saving.set(false),
    });
  }

  protected exportScorm() { this.api.exportScorm(this.lessonId, this.title()); }

  /** Drops empty answer rows before saving or previewing. */
  private clean(): Activity {
    const a = structuredClone(this.act);
    for (const s of a.slides) {
      if (s.options) s.options = s.options.filter(o => o.text.trim());
      if (s.pairs) s.pairs = s.pairs.filter(p => p.left.trim() || p.right.trim());
      if (s.items) s.items = s.items.filter(i => i.trim());
      if (s.cards) s.cards = s.cards.filter(c => c.front.trim() || c.back.trim());
    }
    return a;
  }

  // ---------- paste questions
  protected parsed(): Slide[] {
    const out: Slide[] = [];
    for (const block of this.importText.split(/\n\s*\n/)) {
      const lines = block.split('\n').map(l => l.trim()).filter(Boolean);
      if (!lines.length) continue;
      const tf = lines[0].match(/^(true|false)\s*[:\-]\s*(.+)$/i);
      if (tf && lines.length === 1) { out.push({ id: uid(), type: 'truefalse', statement: tf[2], answer: tf[1].toLowerCase() === 'true', explanation: '' }); continue; }
      const q = lines[0].replace(/^(\d+[.)]|q\d*[:.)])\s*/i, '');
      const opts = lines.slice(1).map(l => {
        const correct = /^\*/.test(l) || /\((correct|answer)\)\s*$/i.test(l);
        return { text: l.replace(/^\*\s*/, '').replace(/^[a-j][.)]\s*/i, '').replace(/\s*\((correct|answer)\)\s*$/i, ''), correct };
      }).filter(o => o.text);
      if (opts.length >= 2 && opts.some(o => o.correct)) out.push({ id: uid(), type: 'mcq', question: q, options: opts, explanation: '' });
    }
    return out;
  }

  protected doImport() {
    const qs = this.parsed();
    this.act.slides.push(...qs);
    this.sel.set(this.act.slides.length - qs.length);
    this.importOpen.set(false); this.importText = ''; this.touch();
    this.toast.success(`${qs.length} question(s) added`);
  }
}
