import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, ElementRef, HostListener, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { IconComponent } from '../../shared/icon.component';

export type Tool = 'select' | 'pen' | 'highlighter' | 'eraser' | 'remover' | 'shape' | 'text' | 'sticky' | 'stamp' | 'laser';
export type Shape = 'line' | 'arrow' | 'darrow' | 'rect' | 'rrect' | 'ellipse' | 'triangle' | 'rtriangle' | 'diamond' | 'pentagon' | 'hexagon' | 'star';
export type Background = 'white' | 'grid' | 'lined' | 'chalk' | 'dots';
type Kind = 'stroke' | Shape | 'text' | 'image' | 'group' | 'sticky' | 'stamp';
interface Pt { x: number; y: number; }
export interface Item {
  id: string; kind: Kind; color: string; width: number; points?: Pt[]; a?: Pt; b?: Pt; text?: string; size?: number;
  erase?: boolean; highlight?: boolean; img?: HTMLImageElement; src?: string; w?: number; h?: number; children?: Item[];
  fill?: boolean; dash?: boolean;
}
/** slide = an imported slide/picture shown behind the ink (annotate on top of it). */
interface Page { items: Item[]; redo: Item[]; background: Background; slide?: HTMLImageElement; slideSrc?: string; }

/** A change to the board, sent to everyone else in a live class and replayed for late joiners. */
export type BoardOp =
  | { t: 'add'; page: number; item: Item; tool?: string }
  | { t: 'remove'; page: number; id: string; tool?: string }
  | { t: 'move'; page: number; id: string; dx: number; dy: number; tool?: string }
  | { t: 'clear'; page: number; tool?: string }
  | { t: 'page'; index: number; tool?: string }
  | { t: 'addPage'; index: number; bg: Background; slideSrc?: string; tool?: string }
  | { t: 'deletePage'; index: number; tool?: string }
  | { t: 'bg'; page: number; bg: Background; tool?: string };

/** Logical board size: everything is stored in these units so drawings stay sharp at any screen size. */
export const BOARD_W = 1600;
export const BOARD_H = 900;
const COLORS = ['#111827', '#ffffff', '#ef4444', '#f97316', '#eab308', '#22c55e', '#0ea5e9', '#6366f1', '#a855f7', '#ec4899'];
const NOTE_COLORS = ['#fef08a', '#bbf7d0', '#bae6fd', '#fbcfe8', '#fed7aa'];
const WIDTHS = [2, 4, 8, 14];
const STAMPS = ['✔', '✘', '★', '?', '!', '☺', '♥', '①', '②', '③', '→', '✎'];
const SHAPES: { id: Shape; label: string; icon: string }[] = [
  { id: 'line', label: 'Line', icon: 'minus' }, { id: 'arrow', label: 'Arrow', icon: 'move-up-right' }, { id: 'darrow', label: 'Double arrow', icon: 'arrow-left-right' },
  { id: 'rect', label: 'Rectangle', icon: 'square' }, { id: 'rrect', label: 'Rounded rectangle', icon: 'square' }, { id: 'ellipse', label: 'Circle / ellipse', icon: 'circle' },
  { id: 'triangle', label: 'Triangle', icon: 'triangle' }, { id: 'rtriangle', label: 'Right-angled triangle', icon: 'triangle-right' },
  { id: 'diamond', label: 'Diamond', icon: 'diamond' }, { id: 'pentagon', label: 'Pentagon', icon: 'pentagon' }, { id: 'hexagon', label: 'Hexagon', icon: 'hexagon' },
  { id: 'star', label: 'Star', icon: 'star' },
];
const uid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36).slice(-4);

/**
 * Teaching whiteboard: pen, highlighter, erasers, 12 shapes (filled or dashed), text, sticky notes, stamps, images,
 * laser pointer, select & move, templates, slides, pages, undo/redo and PNG export. Mouse, touch and stylus.
 * In live classes it emits every change (op) and applies changes from others; it can be read-only or limited to some tools.
 */
@Component({
  selector: 'app-whiteboard',
  imports: [FormsModule, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wb" #root [class.fs]="fullscreen()" [class.ro]="readOnly()">
      @if (!readOnly()) {
        <div class="bar" role="toolbar" aria-label="Whiteboard tools">
          <div class="grp">
            @for (t of visibleTools(); track t.id) {
              @if (t.id === 'shape') {
                <div class="dd">
                  <button type="button" class="tb" [class.on]="tool() === 'shape'" (click)="setTool('shape'); shapeMenu.set(!shapeMenu())" title="Shapes (S)" aria-label="Shapes">
                    <app-icon [name]="shapeIcon()" [size]="18" /><span class="caret">▾</span></button>
                  @if (shapeMenu()) {
                    <div class="menu shapes">
                      @for (s of shapes; track s.id) {
                        <button type="button" class="tb" [class.on]="shape() === s.id" (click)="pickShape(s.id)" [title]="s.label"><app-icon [name]="s.icon" [size]="18" /></button>
                      }
                      <label class="opt"><input type="checkbox" [ngModel]="fill()" (ngModelChange)="fill.set($event)" /> Filled</label>
                      <label class="opt"><input type="checkbox" [ngModel]="dash()" (ngModelChange)="dash.set($event)" /> Dashed</label>
                    </div>
                  }
                </div>
              } @else if (t.id === 'stamp') {
                <div class="dd">
                  <button type="button" class="tb" [class.on]="tool() === 'stamp'" (click)="setTool('stamp'); stampMenu.set(!stampMenu())" title="Stamps (M)" aria-label="Stamps">
                    <span class="stampglyph">{{ stamp() }}</span><span class="caret">▾</span></button>
                  @if (stampMenu()) {
                    <div class="menu stamps">
                      @for (s of stamps; track s) { <button type="button" class="tb" [class.on]="stamp() === s" (click)="stamp.set(s); stampMenu.set(false)">{{ s }}</button> }
                    </div>
                  }
                </div>
              } @else {
                <button type="button" class="tb" [class.on]="tool() === t.id" (click)="setTool(t.id)" [title]="t.label + ' (' + t.key + ')'" [attr.aria-label]="t.label">
                  <app-icon [name]="t.icon" [size]="18" /></button>
              }
            }
            @if (allowed('image')) {
              <label class="tb" title="Insert image" aria-label="Insert image"><app-icon name="image-plus" [size]="18" />
                <input type="file" accept="image/*" hidden (change)="insertImage($event)" /></label>
            }
          </div>
          @if (full()) {
            <div class="grp">
              <label class="tb wide" title="Import slides: pick one or more images (e.g. PowerPoint → File → Export → PNG); each becomes a page">
                <app-icon name="presentation" [size]="16" /> Slides
                <input type="file" accept="image/*" multiple hidden (change)="importSlides($event)" /></label>
              <select class="bg" (change)="insertTemplate($any($event.target).value); $any($event.target).value = ''" aria-label="Insert template">
                <option value="">Templates…</option>
                <optgroup label="Maths">
                  <option value="axes">Graph axes</option><option value="numberline">Number line</option><option value="grid10">Coordinate grid</option>
                  <option value="protractor">Protractor</option><option value="triangle">Triangle ABC</option><option value="circle">Circle with radius</option>
                  <option value="fractions">Fraction circles</option><option value="hundred">Hundred square</option><option value="placevalue">Place value chart</option>
                </optgroup>
                <optgroup label="General">
                  <option value="table">Table 3 × 3</option><option value="venn">Venn diagram</option><option value="clock">Clock face</option><option value="tchart">T-chart (pros / cons)</option>
                </optgroup>
              </select>
            </div>
          }
          <div class="grp colors">
            @for (c of colors; track c) {
              <button type="button" class="sw" [style.background]="c" [class.on]="color() === c" (click)="color.set(c)" [attr.aria-label]="'Colour ' + c"></button>
            }
            <input type="color" class="pick" [ngModel]="color()" (ngModelChange)="color.set($event)" title="Custom colour" />
          </div>
          <div class="grp">
            @for (w of widths; track w) {
              <button type="button" class="tb" [class.on]="width() === w" (click)="width.set(w)" [attr.aria-label]="'Thickness ' + w">
                <span class="dot" [style.width.px]="w + 4" [style.height.px]="w + 4"></span></button>
            }
          </div>
          <div class="grp">
            <button type="button" class="tb" (click)="undo()" [disabled]="!canUndo()" title="Undo (Ctrl+Z)" aria-label="Undo"><app-icon name="undo-2" [size]="18" /></button>
            <button type="button" class="tb" (click)="redo()" [disabled]="!canRedo()" title="Redo (Ctrl+Y)" aria-label="Redo"><app-icon name="redo-2" [size]="18" /></button>
            @if (full()) { <button type="button" class="tb" (click)="clearPage()" title="Clear page" aria-label="Clear page"><app-icon name="trash" [size]="18" /></button> }
          </div>
          @if (full()) {
            <div class="grp">
              <select class="bg" [ngModel]="background()" (ngModelChange)="setBackground($event)" aria-label="Background">
                <option value="white">White</option><option value="grid">Grid</option><option value="dots">Dots</option><option value="lined">Lined</option><option value="chalk">Chalkboard</option>
              </select>
              <button type="button" class="tb" (click)="toggleFullscreen()" [title]="fullscreen() ? 'Exit full screen' : 'Full screen'" aria-label="Full screen">
                <app-icon [name]="fullscreen() ? 'minimize' : 'maximize'" [size]="18" /></button>
            </div>
          }
        </div>
      }

      <div class="stage" #stage>
        <canvas #canvas class="canvas" [class]="'canvas cur-' + (readOnly() ? 'ro' : tool())"
                (pointerdown)="down($event)" (pointermove)="move($event)" (pointerup)="up($event)" (pointercancel)="up($event)" (pointerleave)="leave()"></canvas>
        @if (textAt(); as t) {
          <textarea #textInput class="text-in" [class.note]="t.sticky" [style.left.px]="t.sx" [style.top.px]="t.sy" [style.color]="t.sticky ? '#1f2937' : color()"
                 [style.background]="t.sticky ? noteColor() : null" [style.font-size.px]="fontPx()" rows="2"
                 [(ngModel)]="textValue" (keydown.enter)="onTextEnter($event, t.sticky)" (keydown.escape)="textAt.set(null)" (blur)="commitText()"
                 [placeholder]="t.sticky ? 'Note… (click outside to finish)' : 'Type…'"></textarea>
        }
      </div>

      @if (!hidePages()) {
        <div class="pages">
          <button type="button" class="tb" (click)="go(-1)" [disabled]="pageIndex() === 0 || (readOnly() && followOnly())" aria-label="Previous page"><app-icon name="chevron-left" [size]="18" /></button>
          <span class="small">Page {{ pageIndex() + 1 }} / {{ pageCount() }}</span>
          <button type="button" class="tb" (click)="go(1)" [disabled]="pageIndex() >= pageCount() - 1 || (readOnly() && followOnly())" aria-label="Next page"><app-icon name="chevron-right" [size]="18" /></button>
          @if (!readOnly() && full()) {
            <button type="button" class="tb" (click)="addPage()" title="New page" aria-label="New page"><app-icon name="file-plus" [size]="18" /></button>
            <button type="button" class="tb" (click)="deletePage()" [disabled]="pageCount() < 2" title="Delete page" aria-label="Delete page"><app-icon name="trash-2" [size]="17" /></button>
          }
          @if (selected()) { <button type="button" class="tb wide" (click)="deleteSelected()"><app-icon name="trash-2" [size]="15" /> Delete selected</button> }
          <span class="spacer"></span>
          <button type="button" class="tb wide" (click)="downloadPng()" title="Download this page as PNG"><app-icon name="download" [size]="16" /> PNG</button>
        </div>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .wb { display: flex; flex-direction: column; gap: 8px; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); padding: 10px; height: 100%; }
    .wb.fs { position: fixed; inset: 0; z-index: 1000; border-radius: 0; }
    .bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .grp { display: flex; gap: 3px; align-items: center; padding: 3px; border-radius: 10px; background: var(--surface-2); }
    .tb { width: 36px; height: 36px; border: 0; border-radius: 8px; background: transparent; color: var(--text); display: grid; place-items: center; cursor: pointer; position: relative; font-size: 1.05rem; }
    .tb.wide { width: auto; padding: 0 10px; display: inline-flex; gap: 6px; font-weight: 600; font-size: .82rem; }
    .tb:hover:not(:disabled) { background: var(--surface-3); }
    .tb.on { background: var(--primary); color: var(--primary-text); }
    .tb:disabled { opacity: .35; cursor: default; }
    .caret { position: absolute; right: 1px; bottom: 0; font-size: .55rem; }
    .stampglyph { font-size: 1.15rem; line-height: 1; }
    .dd { position: relative; }
    .menu { position: absolute; top: 40px; left: 0; z-index: 20; background: var(--surface); border: 1px solid var(--border); border-radius: 10px; padding: 6px;
      box-shadow: 0 10px 30px rgba(0,0,0,.15); display: grid; gap: 3px; }
    .menu.shapes { grid-template-columns: repeat(4, 36px); }
    .menu.stamps { grid-template-columns: repeat(6, 36px); }
    .opt { grid-column: 1 / -1; display: flex; align-items: center; gap: 6px; font-size: .8rem; padding: 2px 4px; }
    .dot { border-radius: 50%; background: currentColor; display: block; }
    .colors { padding: 5px 6px; gap: 5px; }
    .sw { width: 22px; height: 22px; border-radius: 50%; border: 2px solid var(--border); cursor: pointer; padding: 0; }
    .sw.on { outline: 2px solid var(--primary); outline-offset: 2px; }
    .pick { width: 26px; height: 26px; border: 0; padding: 0; background: none; cursor: pointer; }
    .bg { height: 36px; border-radius: 8px; border: 1px solid var(--border); background: var(--surface); color: var(--text); padding: 0 8px; }
    .stage { position: relative; flex: 1; min-height: 0; display: grid; place-items: center; }
    .canvas { width: 100%; aspect-ratio: 16 / 9; max-height: 100%; border-radius: 10px; box-shadow: inset 0 0 0 1px var(--border); touch-action: none; display: block; background: #fff; }
    .wb.fs .canvas { width: auto; height: 100%; max-width: 100%; }
    .cur-pen, .cur-highlighter, .cur-shape, .cur-stamp { cursor: crosshair; } .cur-select { cursor: move; } .cur-remover { cursor: not-allowed; }
    .cur-eraser { cursor: cell; } .cur-text, .cur-sticky { cursor: text; } .cur-laser { cursor: none; } .cur-ro { cursor: default; }
    .text-in { position: absolute; min-width: 180px; border: 1px dashed var(--primary); background: rgba(255,255,255,.9); outline: none; padding: 2px 6px; font-family: inherit;
      font-weight: 600; resize: both; }
    .text-in.note { width: 240px; height: 160px; border: 0; box-shadow: 0 6px 16px rgba(0,0,0,.2); padding: 10px; font-weight: 500; }
    .pages { display: flex; align-items: center; gap: 6px; }
  `],
})
export class WhiteboardComponent implements AfterViewInit {
  private readonly canvasRef = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly stageRef = viewChild.required<ElementRef<HTMLDivElement>>('stage');
  private readonly rootRef = viewChild.required<ElementRef<HTMLDivElement>>('root');
  private readonly textInput = viewChild<ElementRef<HTMLTextAreaElement>>('textInput');

  /** View only (a learner watching a live class). */
  readonly readOnly = input(false);
  /** Tools a learner was given in a live class (null = all tools). */
  readonly allowedTools = input<string[] | null>(null);
  /** When read-only, learners follow the teacher's page instead of turning pages themselves. */
  readonly followOnly = input(true);
  readonly hidePages = input(false);
  /** Every local change (live classes send these to the others). */
  readonly op = output<BoardOp>();
  /** Laser pointer positions (board units), for live classes. */
  readonly pointer = output<Pt>();

  protected readonly tools: { id: Tool; label: string; icon: string; key: string }[] = [
    { id: 'select', label: 'Select & move', icon: 'mouse-pointer-2', key: 'V' },
    { id: 'pen', label: 'Pen', icon: 'pen-line', key: 'P' }, { id: 'highlighter', label: 'Highlighter', icon: 'highlighter', key: 'H' },
    { id: 'eraser', label: 'Eraser', icon: 'eraser', key: 'E' }, { id: 'remover', label: 'Remove objects', icon: 'scissors', key: 'X' },
    { id: 'shape', label: 'Shapes', icon: 'shapes', key: 'S' }, { id: 'text', label: 'Text', icon: 'type', key: 'T' },
    { id: 'sticky', label: 'Sticky note', icon: 'sticky-note', key: 'N' }, { id: 'stamp', label: 'Stamps', icon: 'stamp', key: 'M' },
    { id: 'laser', label: 'Laser pointer', icon: 'mouse-pointer-click', key: 'K' },
  ];
  protected readonly shapes = SHAPES;
  protected readonly stamps = STAMPS;
  protected readonly colors = COLORS;
  protected readonly widths = WIDTHS;

  readonly tool = signal<Tool>('pen');
  readonly shape = signal<Shape>('rect');
  readonly stamp = signal('✔');
  readonly fill = signal(false);
  readonly dash = signal(false);
  readonly color = signal('#111827');
  readonly width = signal(4);
  readonly fullscreen = signal(false);
  protected readonly shapeMenu = signal(false);
  protected readonly stampMenu = signal(false);
  protected readonly noteColor = signal(NOTE_COLORS[0]);
  private readonly pages = signal<Page[]>([{ items: [], redo: [], background: 'white' }]);
  readonly pageIndex = signal(0);
  readonly pageCount = computed(() => this.pages().length);
  readonly background = computed(() => this.pages()[this.pageIndex()].background);
  protected readonly canUndo = signal(false);
  protected readonly canRedo = signal(false);
  protected readonly selected = signal<Item | null>(null);
  protected readonly textAt = signal<{ x: number; y: number; sx: number; sy: number; sticky: boolean } | null>(null);
  protected readonly fontPx = computed(() => (16 + this.width() * 3) * this.scale());
  protected readonly shapeIcon = computed(() => SHAPES.find(s => s.id === this.shape())?.icon ?? 'square');
  protected readonly full = computed(() => this.allowedTools() === null);
  protected readonly visibleTools = computed(() => this.tools.filter(t => this.allowed(t.id)));
  protected textValue = '';

  private ink = document.createElement('canvas');
  private current: Item | null = null;
  private drag: { item: Item; from: Pt; dx: number; dy: number } | null = null;
  private laser: { x: number; y: number; t: number }[] = [];
  private remoteLaser: { x: number; y: number; t: number }[] = [];
  private laserLoop = 0;
  private dpr = 1;
  private readonly scale = signal(1);
  private resizeObs?: ResizeObserver;
  private lastPointer = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.resizeObs?.disconnect(); cancelAnimationFrame(this.laserLoop); });
  }

  ngAfterViewInit() {
    this.resizeObs = new ResizeObserver(() => this.resize());
    this.resizeObs.observe(this.stageRef().nativeElement);
    this.resize();
    document.addEventListener('fullscreenchange', () => { this.fullscreen.set(!!document.fullscreenElement); setTimeout(() => this.resize(), 50); });
    const allowed = this.allowedTools();
    if (allowed && allowed.length && !allowed.includes(this.tool())) this.tool.set(allowed[0] as Tool);
  }

  /** The canvas that shows the board (used by the recorder). */
  get canvas(): HTMLCanvasElement { return this.canvasRef().nativeElement; }

  allowed(id: string) { const a = this.allowedTools(); return a === null || a.includes(id); }

  // ---------------------------------------------------------------- tools & pages
  setTool(t: Tool) { this.commitText(); this.tool.set(t); if (t !== 'shape') this.shapeMenu.set(false); if (t !== 'stamp') this.stampMenu.set(false); if (t !== 'select') this.selected.set(null); this.render(); }
  protected pickShape(s: Shape) { this.shape.set(s); this.shapeMenu.set(false); this.tool.set('shape'); }

  setBackground(b: Background, emit = true) {
    this.pages.update(ps => ps.map((p, i) => (i === this.pageIndex() ? { ...p, background: b } : p)));
    if (emit) {
      if (b === 'chalk' && this.color() === '#111827') this.color.set('#ffffff');
      if (b !== 'chalk' && this.color() === '#ffffff') this.color.set('#111827');
      this.op.emit({ t: 'bg', page: this.pageIndex(), bg: b });
    }
    this.render();
  }
  addPage(emit = true, bg?: Background, slideSrc?: string, at?: number) {
    const index = at ?? this.pageIndex() + 1;
    const page: Page = { items: [], redo: [], background: bg ?? this.background() };
    if (slideSrc) this.setSlide(page, slideSrc);
    this.pages.update(ps => [...ps.slice(0, index), page, ...ps.slice(index)]);
    this.pageIndex.set(index);
    if (emit) this.op.emit({ t: 'addPage', index, bg: page.background, slideSrc });
    this.afterChange();
  }
  deletePage(emit = true, index = this.pageIndex()) {
    if (this.pageCount() < 2) return;
    if (emit && !confirm('Delete this page?')) return;
    this.pages.update(ps => ps.filter((_, x) => x !== index));
    this.pageIndex.set(Math.max(0, Math.min(this.pageIndex(), this.pageCount() - 1)));
    if (emit) this.op.emit({ t: 'deletePage', index });
    this.afterChange();
  }
  go(step: number) { this.goTo(this.pageIndex() + step); }
  goTo(index: number, emit = true) {
    this.commitText();
    this.pageIndex.set(Math.min(this.pageCount() - 1, Math.max(0, index)));
    this.selected.set(null);
    if (emit) this.op.emit({ t: 'page', index: this.pageIndex() });
    this.afterChange();
  }
  undo() {
    const p = this.page(); const it = p.items.pop();
    if (it) { p.redo.push(it); this.op.emit({ t: 'remove', page: this.pageIndex(), id: it.id }); }
    this.afterChange();
  }
  redo() {
    const p = this.page(); const it = p.redo.pop();
    if (it) { p.items.push(it); this.op.emit({ t: 'add', page: this.pageIndex(), item: this.serialize(it) }); }
    this.afterChange();
  }
  clearPage() {
    const p = this.page();
    if (!p.items.length || !confirm('Clear everything on this page?')) return;
    p.redo = [...p.items].reverse();
    p.items = [];
    this.op.emit({ t: 'clear', page: this.pageIndex() });
    this.afterChange();
  }
  protected deleteSelected() {
    const s = this.selected();
    if (!s) return;
    this.removeItem(this.pageIndex(), s.id, true);
    this.selected.set(null);
  }
  async toggleFullscreen() {
    if (document.fullscreenElement) await document.exitFullscreen();
    else await this.rootRef().nativeElement.requestFullscreen().catch(() => this.fullscreen.update(v => !v));
    setTimeout(() => this.resize(), 80);
  }

  insertImage(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    (e.target as HTMLInputElement).value = '';
    if (!file) return;
    this.shrink(file, 1400).then(src => {
      const img = new Image();
      img.onload = () => {
        const s = Math.min((BOARD_W * 0.7) / img.width, (BOARD_H * 0.7) / img.height, 1);
        const w = img.width * s, h = img.height * s;
        this.push({ id: uid(), kind: 'image', color: '', width: 0, img, src, a: { x: (BOARD_W - w) / 2, y: (BOARD_H - h) / 2 }, w, h }, 'image');
      };
      img.src = src;
    });
  }

  /** Each picked image becomes a page (slide) to annotate; fills the current page first if it is empty. */
  importSlides(e: Event) {
    const files = Array.from((e.target as HTMLInputElement).files ?? []).filter(f => f.type.startsWith('image/'))
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
    (e.target as HTMLInputElement).value = '';
    if (!files.length) return;
    Promise.all(files.map(f => this.shrink(f, 1600))).then(srcs => {
      const cur = this.page();
      srcs.forEach((src, i) => {
        if (i === 0 && !cur.items.length && !cur.slide) {
          this.setSlide(cur, src);
          this.op.emit({ t: 'deletePage', index: this.pageIndex() });
          this.op.emit({ t: 'addPage', index: this.pageIndex(), bg: 'white', slideSrc: src });
          this.op.emit({ t: 'page', index: this.pageIndex() });
          this.afterChange();
        } else {
          this.addPage(true, 'white', src);
        }
      });
    });
  }

  /** Ready-made drawings for lessons (one undo removes the whole template). */
  insertTemplate(name: string) {
    if (!name) return;
    const c = this.background() === 'chalk' ? '#ffffff' : '#111827', w = 3;
    const L = (x1: number, y1: number, x2: number, y2: number, kind: Kind = 'line', width = w): Item => ({ id: uid(), kind, color: c, width, a: { x: x1, y: y1 }, b: { x: x2, y: y2 } });
    const T = (x: number, y: number, text: string, size = 26): Item => ({ id: uid(), kind: 'text', color: c, width: w, a: { x, y }, text, size });
    const E = (cx: number, cy: number, r: number, width = w, color = c, fill = false): Item => ({ id: uid(), kind: 'ellipse', color, width, a: { x: cx - r, y: cy - r }, b: { x: cx + r, y: cy + r }, fill });
    const kids: Item[] = [];
    if (name === 'axes') {
      kids.push(L(200, 450, 1400, 450, 'arrow'), L(800, 820, 800, 80, 'arrow'));
      for (let x = 250; x <= 1350; x += 50) if (x !== 800) kids.push(L(x, 442, x, 458, 'line', 2));
      for (let y = 100; y <= 800; y += 50) if (y !== 450) kids.push(L(792, y, 808, y, 'line', 2));
      kids.push(T(1410, 480, 'x'), T(815, 85, 'y'), T(770, 478, '0', 22));
    } else if (name === 'numberline') {
      kids.push(L(800, 450, 1460, 450, 'arrow'), L(800, 450, 140, 450, 'arrow'));
      for (let n = -10; n <= 10; n++) { const x = 800 + n * 60; kids.push(L(x, 435, x, 465, 'line', 2)); if (n % 2 === 0) kids.push(T(x - (n < 0 ? 14 : 7), 495, String(n), 22)); }
    } else if (name === 'grid10') {
      for (let i = 0; i <= 20; i++) { kids.push(L(400 + i * 40, 50, 400 + i * 40, 850, 'line', i === 10 ? 3 : 1), L(400, 50 + i * 40, 1200, 50 + i * 40, 'line', i === 10 ? 3 : 1)); }
      kids.push(T(1210, 450, 'x'), T(810, 40, 'y'));
    } else if (name === 'table') {
      const x0 = 400, y0 = 250, W = 800, H = 400;
      for (let i = 0; i <= 3; i++) kids.push(L(x0, y0 + (H / 3) * i, x0 + W, y0 + (H / 3) * i), L(x0 + (W / 3) * i, y0, x0 + (W / 3) * i, y0 + H));
    } else if (name === 'triangle') {
      kids.push(L(800, 200, 500, 700), L(500, 700, 1100, 700), L(1100, 700, 800, 200), T(790, 175, 'A'), T(465, 715, 'B'), T(1112, 715, 'C'));
    } else if (name === 'circle') {
      kids.push(E(800, 450, 250), L(800, 450, 1050, 450), E(800, 450, 4, 8), T(910, 425, 'r'), T(770, 480, 'O', 22));
    } else if (name === 'protractor') {
      const cx = 800, cy = 700, r = 420;
      const pts: Pt[] = []; for (let a = 0; a <= 180; a += 2) pts.push({ x: cx + r * Math.cos(Math.PI - (a * Math.PI) / 180), y: cy - r * Math.sin(Math.PI - (a * Math.PI) / 180) });
      kids.push({ id: uid(), kind: 'stroke', color: c, width: 3, points: pts }, L(cx - r, cy, cx + r, cy));
      for (let a = 0; a <= 180; a += 10) {
        const rad = Math.PI - (a * Math.PI) / 180, len = a % 30 === 0 ? 40 : 22;
        kids.push(L(cx + r * Math.cos(rad), cy - r * Math.sin(rad), cx + (r - len) * Math.cos(rad), cy - (r - len) * Math.sin(rad), 'line', 2));
        if (a % 30 === 0) kids.push(T(cx + (r - 75) * Math.cos(rad) - 14, cy - (r - 75) * Math.sin(rad), String(a), 20));
      }
      kids.push(E(cx, cy, 5, 8));
    } else if (name === 'fractions') {
      [[350, 1], [800, 2], [1250, 4]].forEach(([x, n]) => {
        kids.push(E(x, 420, 170));
        for (let i = 0; i < n; i++) { if (n > 1) { const a = (i * 2 * Math.PI) / n; kids.push(L(x, 420, x + 170 * Math.cos(a), 420 + 170 * Math.sin(a))); } }
        kids.push(T(x - 30, 650, n === 1 ? '1 whole' : n === 2 ? 'halves' : 'quarters', 24));
      });
    } else if (name === 'hundred') {
      for (let i = 0; i <= 10; i++) kids.push(L(500 + i * 60, 120, 500 + i * 60, 720, 'line', 2), L(500, 120 + i * 60, 1100, 120 + i * 60, 'line', 2));
      for (let n = 1; n <= 100; n++) { const r = Math.floor((n - 1) / 10), col = (n - 1) % 10; kids.push(T(510 + col * 60 + (n < 10 ? 10 : n === 100 ? -4 : 4), 150 + r * 60, String(n), 20)); }
    } else if (name === 'placevalue') {
      const cols = ['Thousands', 'Hundreds', 'Tens', 'Ones'];
      for (let i = 0; i <= 4; i++) kids.push(L(300 + i * 250, 200, 300 + i * 250, 700));
      kids.push(L(300, 200, 1300, 200), L(300, 290, 1300, 290), L(300, 700, 1300, 700));
      cols.forEach((t, i) => kids.push(T(320 + i * 250, 245, t, 26)));
    } else if (name === 'venn') {
      kids.push(E(650, 450, 280, 4, '#0ea5e9'), E(950, 450, 280, 4, '#ef4444'), { id: uid(), kind: 'rect', color: c, width: 3, a: { x: 250, y: 100 }, b: { x: 1350, y: 800 } }, T(270, 130, 'ξ'), T(520, 450, 'A'), T(1050, 450, 'B'));
    } else if (name === 'clock') {
      kids.push(E(800, 450, 320, 6));
      for (let h = 1; h <= 12; h++) { const a = (h * Math.PI) / 6 - Math.PI / 2; kids.push(T(800 + 260 * Math.cos(a) - (h > 9 ? 16 : 8), 450 + 260 * Math.sin(a), String(h), 34)); }
      for (let m = 0; m < 60; m++) { const a = (m * Math.PI) / 30, len = m % 5 === 0 ? 24 : 10; kids.push(L(800 + 320 * Math.cos(a), 450 + 320 * Math.sin(a), 800 + (320 - len) * Math.cos(a), 450 + (320 - len) * Math.sin(a), 'line', m % 5 === 0 ? 4 : 2)); }
      kids.push(L(800, 450, 800, 250, 'line', 8), L(800, 450, 950, 450, 'line', 10), E(800, 450, 8, 12));
    } else if (name === 'tchart') {
      kids.push(L(300, 200, 1300, 200, 'line', 4), L(800, 120, 800, 800, 'line', 4), T(480, 160, 'For / Pros', 32), T(980, 160, 'Against / Cons', 32));
    }
    if (kids.length) this.push({ id: uid(), kind: 'group', color: c, width: w, children: kids }, 'template');
  }

  /** PNG of a page at board resolution. */
  pageBlob(index = this.pageIndex()): Promise<Blob> {
    const c = document.createElement('canvas');
    c.width = BOARD_W; c.height = BOARD_H;
    const ink = document.createElement('canvas');
    ink.width = BOARD_W; ink.height = BOARD_H;
    const p = this.pages()[index];
    this.paintBackground(c.getContext('2d')!, p.background, 1);
    this.paintSlide(c.getContext('2d')!, p, 1);
    const ictx = ink.getContext('2d')!;
    for (const it of p.items) this.drawItem(ictx, it, 1);
    c.getContext('2d')!.drawImage(ink, 0, 0);
    return new Promise(res => c.toBlob(b => res(b!), 'image/png'));
  }

  async allPageBlobs(): Promise<Blob[]> {
    const out: Blob[] = [];
    for (let i = 0; i < this.pageCount(); i++) out.push(await this.pageBlob(i));
    return out;
  }

  async downloadPng() {
    const b = await this.pageBlob();
    const a = document.createElement('a');
    a.href = URL.createObjectURL(b);
    a.download = `whiteboard-page-${this.pageIndex() + 1}.png`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  }

  // ---------------------------------------------------------------- live sync
  /** The whole board as text (for people who join late). */
  snapshot(): string {
    return JSON.stringify({ index: this.pageIndex(), pages: this.pages().map(p => ({ background: p.background, slideSrc: p.slideSrc ?? null, items: p.items.map(i => this.serialize(i)) })) });
  }

  load(json: string | null) {
    if (!json) return;
    try {
      const d = JSON.parse(json) as { index: number; pages: { background: Background; slideSrc: string | null; items: Item[] }[] };
      const pages = d.pages.map(p => { const page: Page = { items: p.items.map(i => this.hydrate(i)), redo: [], background: p.background }; if (p.slideSrc) this.setSlide(page, p.slideSrc); return page; });
      if (!pages.length) return;
      this.pages.set(pages);
      this.pageIndex.set(Math.min(d.index, pages.length - 1));
      this.afterChange();
    } catch { /* ignore a broken snapshot */ }
  }

  /** Applies a change made by someone else (does not emit it again). */
  apply(o: BoardOp) {
    switch (o.t) {
      case 'add': { const p = this.pages()[o.page]; if (!p) return; p.items = p.items.filter(i => i.id !== o.item.id); p.items.push(this.hydrate(o.item)); break; }
      case 'remove': this.removeItem(o.page, o.id, false); return;
      case 'move': { const it = this.pages()[o.page]?.items.find(i => i.id === o.id); if (it) this.translate(it, o.dx, o.dy); break; }
      case 'clear': { const p = this.pages()[o.page]; if (p) { p.items = []; p.redo = []; } break; }
      case 'page': if (o.index < this.pageCount()) { this.pageIndex.set(o.index); this.selected.set(null); } break;
      case 'addPage': {
        const page: Page = { items: [], redo: [], background: o.bg };
        if (o.slideSrc) this.setSlide(page, o.slideSrc);
        this.pages.update(ps => [...ps.slice(0, o.index), page, ...ps.slice(o.index)]);
        break;
      }
      case 'deletePage': if (this.pageCount() > 1) { this.pages.update(ps => ps.filter((_, x) => x !== o.index)); this.pageIndex.set(Math.min(this.pageIndex(), this.pageCount() - 1)); } break;
      case 'bg': this.pages.update(ps => ps.map((p, i) => (i === o.page ? { ...p, background: o.bg } : p))); break;
    }
    this.afterChange();
  }

  /** Shows someone else's laser pointer. */
  showLaser(x: number, y: number) {
    this.remoteLaser.push({ x, y, t: performance.now() });
    this.runLaser();
  }

  // ---------------------------------------------------------------- pointer input
  protected down(e: PointerEvent) {
    if (this.readOnly()) return;
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    this.shapeMenu.set(false); this.stampMenu.set(false);
    const p = this.pt(e);
    const t = this.tool();
    if (t === 'text' || t === 'sticky') { this.startText(e, p, t === 'sticky'); return; }
    if (t === 'stamp') { this.push({ id: uid(), kind: 'stamp', color: this.color(), width: this.width(), a: p, text: this.stamp(), size: 40 + this.width() * 6 }, 'stamp'); return; }
    this.canvas.setPointerCapture(e.pointerId);
    if (t === 'laser') { this.laser.push({ ...p, t: performance.now() }); this.runLaser(); this.pointer.emit(p); return; }
    if (t === 'select') {
      const hit = this.hit(p);
      this.selected.set(hit);
      this.drag = hit ? { item: hit, from: p, dx: 0, dy: 0 } : null;
      this.render();
      return;
    }
    if (t === 'remover') { this.removeAt(p); return; }
    const color = this.color(), w = this.width();
    if (t === 'pen' || t === 'highlighter' || t === 'eraser') {
      this.current = { id: uid(), kind: 'stroke', color, width: t === 'highlighter' ? w * 4 : t === 'eraser' ? w * 5 : w, points: [p], erase: t === 'eraser', highlight: t === 'highlighter' };
    } else {
      this.current = { id: uid(), kind: this.shape(), color, width: w, a: p, b: p, fill: this.fill(), dash: this.dash() };
    }
    this.render();
  }

  protected move(e: PointerEvent) {
    if (this.readOnly()) return;
    const t = this.tool();
    if (t === 'laser') {
      if (e.buttons || e.pointerType === 'mouse') {
        const p = this.pt(e);
        this.laser.push({ ...p, t: performance.now() });
        this.runLaser();
        const now = performance.now();
        if (now - this.lastPointer > 40) { this.lastPointer = now; this.pointer.emit(p); }
      }
      return;
    }
    if (t === 'remover' && e.buttons) { this.removeAt(this.pt(e)); return; }
    if (this.drag) {
      const p = this.pt(e), dx = p.x - this.drag.from.x, dy = p.y - this.drag.from.y;
      this.translate(this.drag.item, dx, dy);
      this.drag.from = p; this.drag.dx += dx; this.drag.dy += dy;
      this.render();
      return;
    }
    if (!this.current) return;
    const events = (e as PointerEvent & { getCoalescedEvents?: () => PointerEvent[] }).getCoalescedEvents?.() ?? [e];
    if (this.current.kind === 'stroke') for (const ev of events) this.current.points!.push(this.pt(ev));
    else {
      let b = this.pt(e);
      if (e.shiftKey) { const s = Math.max(Math.abs(b.x - this.current.a!.x), Math.abs(b.y - this.current.a!.y)); b = { x: this.current.a!.x + Math.sign(b.x - this.current.a!.x) * s, y: this.current.a!.y + Math.sign(b.y - this.current.a!.y) * s }; }
      this.current.b = b;
    }
    this.render();
  }

  protected up(e: PointerEvent) {
    if (this.canvas.hasPointerCapture?.(e.pointerId)) this.canvas.releasePointerCapture(e.pointerId);
    if (this.drag) {
      const d = this.drag; this.drag = null;
      if (Math.abs(d.dx) + Math.abs(d.dy) > 0.5) this.op.emit({ t: 'move', page: this.pageIndex(), id: d.item.id, dx: d.dx, dy: d.dy, tool: 'select' });
      return;
    }
    if (!this.current) return;
    const it = this.current;
    this.current = null;
    const tiny = it.kind === 'stroke' ? false : Math.hypot(it.b!.x - it.a!.x, it.b!.y - it.a!.y) < 3;
    if (!tiny) this.push(it, it.kind === 'stroke' ? (it.erase ? 'eraser' : it.highlight ? 'highlighter' : 'pen') : 'shape'); else this.render();
  }

  protected leave() { if (this.tool() === 'laser') this.runLaser(); }

  private startText(e: PointerEvent, p: Pt, sticky: boolean) {
    this.commitText();
    const stage = this.stageRef().nativeElement.getBoundingClientRect();
    this.textValue = '';
    if (sticky) this.noteColor.set(NOTE_COLORS[Math.floor(Math.random() * NOTE_COLORS.length)]);
    this.textAt.set({ x: p.x, y: p.y, sx: e.clientX - stage.left, sy: e.clientY - stage.top, sticky });
    setTimeout(() => this.textInput()?.nativeElement.focus(), 0);
  }

  protected onTextEnter(e: Event, sticky: boolean) {
    if ((e as KeyboardEvent).shiftKey || sticky) return;
    e.preventDefault();
    this.commitText();
  }

  protected commitText() {
    const t = this.textAt();
    if (!t) return;
    const value = this.textValue.trim();
    this.textAt.set(null);
    if (!value) return;
    if (t.sticky) this.push({ id: uid(), kind: 'sticky', color: this.noteColor(), width: 0, a: { x: t.x, y: t.y }, w: 260, h: 180, text: value, size: 24 }, 'sticky');
    else this.push({ id: uid(), kind: 'text', color: this.color(), width: this.width(), a: { x: t.x, y: t.y + (16 + this.width() * 3) / 2 }, text: value, size: 16 + this.width() * 3 }, 'text');
  }

  @HostListener('window:keydown', ['$event'])
  protected keys(e: KeyboardEvent) {
    if (this.readOnly()) return;
    const target = e.target as HTMLElement;
    if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT' || target.isContentEditable)) return;
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') { e.preventDefault(); e.shiftKey ? this.redo() : this.undo(); return; }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') { e.preventDefault(); this.redo(); return; }
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    if ((e.key === 'Delete' || e.key === 'Backspace') && this.selected()) { e.preventDefault(); this.deleteSelected(); return; }
    if (!this.current && this.full() && (e.key === 'PageDown' || e.key === 'ArrowRight')) { e.preventDefault(); this.go(1); return; }
    if (!this.current && this.full() && (e.key === 'PageUp' || e.key === 'ArrowLeft')) { e.preventDefault(); this.go(-1); return; }
    const t = this.tools.find(x => x.key.toLowerCase() === e.key.toLowerCase());
    if (t && this.allowed(t.id)) this.setTool(t.id);
  }

  // ---------------------------------------------------------------- model helpers
  private page(): Page { return this.pages()[this.pageIndex()]; }

  private push(it: Item, tool: string) {
    const p = this.page();
    p.items.push(it);
    p.redo = [];
    this.op.emit({ t: 'add', page: this.pageIndex(), item: this.serialize(it), tool });
    this.afterChange();
  }

  private removeItem(page: number, id: string, emit: boolean) {
    const p = this.pages()[page];
    if (!p) return;
    const it = p.items.find(i => i.id === id);
    if (!it) return;
    p.items = p.items.filter(i => i.id !== id);
    if (emit) { p.redo.push(it); this.op.emit({ t: 'remove', page, id, tool: 'remover' }); }
    if (this.selected()?.id === id) this.selected.set(null);
    this.afterChange();
  }

  private removeAt(p: Pt) {
    const hit = this.hit(p);
    if (hit) this.removeItem(this.pageIndex(), hit.id, true);
  }

  private serialize(it: Item): Item {
    const { img, ...rest } = it;
    void img;
    return { ...rest, children: it.children?.map(c => this.serialize(c)) };
  }

  private hydrate(it: Item): Item {
    const out: Item = { ...it, children: it.children?.map(c => this.hydrate(c)) };
    if (it.kind === 'image' && it.src) { const img = new Image(); img.onload = () => this.render(); img.src = it.src; out.img = img; }
    return out;
  }

  private setSlide(page: Page, src: string) {
    const img = new Image();
    img.onload = () => this.render();
    img.src = src;
    page.slide = img;
    page.slideSrc = src;
  }

  /** Downscales a picked picture to a JPEG data URL (small enough to send to a live class). */
  private shrink(file: File, max: number): Promise<string> {
    return new Promise((res, rej) => {
      const img = new Image();
      img.onload = () => {
        const k = Math.min(1, max / Math.max(img.width, img.height));
        const c = document.createElement('canvas');
        c.width = Math.round(img.width * k); c.height = Math.round(img.height * k);
        const ctx = c.getContext('2d')!;
        ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, c.width, c.height);
        ctx.drawImage(img, 0, 0, c.width, c.height);
        URL.revokeObjectURL(img.src);
        res(c.toDataURL('image/jpeg', 0.85));
      };
      img.onerror = rej;
      img.src = URL.createObjectURL(file);
    });
  }

  private translate(it: Item, dx: number, dy: number) {
    if (it.points) it.points = it.points.map(p => ({ x: p.x + dx, y: p.y + dy }));
    if (it.a) it.a = { x: it.a.x + dx, y: it.a.y + dy };
    if (it.b) it.b = { x: it.b.x + dx, y: it.b.y + dy };
    it.children?.forEach(c => this.translate(c, dx, dy));
  }

  private bbox(it: Item): { x1: number; y1: number; x2: number; y2: number } {
    if (it.kind === 'group') {
      const bs = (it.children ?? []).map(c => this.bbox(c));
      return { x1: Math.min(...bs.map(b => b.x1)), y1: Math.min(...bs.map(b => b.y1)), x2: Math.max(...bs.map(b => b.x2)), y2: Math.max(...bs.map(b => b.y2)) };
    }
    if (it.points?.length) {
      const xs = it.points.map(p => p.x), ys = it.points.map(p => p.y), pad = it.width / 2 + 4;
      return { x1: Math.min(...xs) - pad, y1: Math.min(...ys) - pad, x2: Math.max(...xs) + pad, y2: Math.max(...ys) + pad };
    }
    if (it.kind === 'image' || it.kind === 'sticky') return { x1: it.a!.x, y1: it.a!.y, x2: it.a!.x + (it.w ?? 0), y2: it.a!.y + (it.h ?? 0) };
    if (it.kind === 'text' || it.kind === 'stamp') {
      const size = it.size ?? 24, lines = (it.text ?? '').split('\n');
      const w = Math.max(...lines.map(l => l.length)) * size * 0.6;
      return it.kind === 'stamp' ? { x1: it.a!.x - size / 2, y1: it.a!.y - size / 2, x2: it.a!.x + size / 2, y2: it.a!.y + size / 2 }
        : { x1: it.a!.x, y1: it.a!.y - size / 2, x2: it.a!.x + w, y2: it.a!.y - size / 2 + lines.length * size * 1.2 };
    }
    const a = it.a!, b = it.b!;
    return { x1: Math.min(a.x, b.x) - 6, y1: Math.min(a.y, b.y) - 6, x2: Math.max(a.x, b.x) + 6, y2: Math.max(a.y, b.y) + 6 };
  }

  private hit(p: Pt): Item | null {
    const items = this.page().items;
    for (let i = items.length - 1; i >= 0; i--) {
      const it = items[i];
      if (it.erase) continue;
      const b = this.bbox(it);
      if (p.x >= b.x1 && p.x <= b.x2 && p.y >= b.y1 && p.y <= b.y2) return it;
    }
    return null;
  }

  private afterChange() {
    const p = this.page();
    if (!p) return;
    this.canUndo.set(p.items.length > 0);
    this.canRedo.set(p.redo.length > 0);
    this.render();
  }

  // ---------------------------------------------------------------- rendering
  private resize() {
    const c = this.canvas;
    const cssW = c.clientWidth || this.stageRef().nativeElement.clientWidth;
    if (!cssW) return;
    this.dpr = Math.min(window.devicePixelRatio || 1, 2);
    const cssH = c.clientHeight || cssW * 9 / 16;
    c.width = Math.round(cssW * this.dpr);
    c.height = Math.round(cssH * this.dpr);
    this.ink.width = c.width;
    this.ink.height = c.height;
    this.scale.set(cssW / BOARD_W);
    this.render();
  }

  private render() {
    const c = this.canvas;
    if (!c?.width || !this.page()) return;
    const s = c.width / BOARD_W;
    const ctx = c.getContext('2d')!;
    this.paintBackground(ctx, this.background(), s);
    this.paintSlide(ctx, this.page(), s);
    const ictx = this.ink.getContext('2d')!;
    ictx.clearRect(0, 0, this.ink.width, this.ink.height);
    for (const it of this.page().items) this.drawItem(ictx, it, s);
    if (this.current) this.drawItem(ictx, this.current, s);
    ctx.drawImage(this.ink, 0, 0);
    const sel = this.selected();
    if (sel) {
      const b = this.bbox(sel);
      ctx.save(); ctx.setLineDash([6, 4]); ctx.strokeStyle = '#6366f1'; ctx.lineWidth = 2;
      ctx.strokeRect(b.x1 * s, b.y1 * s, (b.x2 - b.x1) * s, (b.y2 - b.y1) * s); ctx.restore();
    }
    this.drawLaser(ctx, s, this.laser, '239, 68, 68');
    this.drawLaser(ctx, s, this.remoteLaser, '14, 165, 233');
  }

  private paintBackground(ctx: CanvasRenderingContext2D, bg: Background, s: number) {
    const W = BOARD_W * s, H = BOARD_H * s;
    ctx.globalCompositeOperation = 'source-over';
    ctx.globalAlpha = 1;
    ctx.fillStyle = bg === 'chalk' ? '#1f3b2d' : '#ffffff';
    ctx.fillRect(0, 0, W, H);
    if (bg === 'grid' || bg === 'lined') {
      ctx.strokeStyle = bg === 'grid' ? '#e2e8f0' : '#cfe0f5';
      ctx.lineWidth = Math.max(1, s);
      const step = (bg === 'grid' ? 40 : 48) * s;
      ctx.beginPath();
      for (let y = step; y < H; y += step) { ctx.moveTo(0, y); ctx.lineTo(W, y); }
      if (bg === 'grid') for (let x = step; x < W; x += step) { ctx.moveTo(x, 0); ctx.lineTo(x, H); }
      ctx.stroke();
      if (bg === 'lined') { ctx.strokeStyle = '#fca5a5'; ctx.beginPath(); ctx.moveTo(90 * s, 0); ctx.lineTo(90 * s, H); ctx.stroke(); }
    }
    if (bg === 'dots') {
      ctx.fillStyle = '#cbd5e1';
      const step = 40 * s;
      for (let y = step; y < H; y += step) for (let x = step; x < W; x += step) { ctx.beginPath(); ctx.arc(x, y, Math.max(1, 1.6 * s), 0, Math.PI * 2); ctx.fill(); }
    }
  }

  /** Imported slide, fitted inside the board (letterboxed). */
  private paintSlide(ctx: CanvasRenderingContext2D, p: Page, s: number) {
    const img = p.slide;
    if (!img || !img.complete || !img.naturalWidth) return;
    const k = Math.min(BOARD_W / img.naturalWidth, BOARD_H / img.naturalHeight);
    const w = img.naturalWidth * k, h = img.naturalHeight * k;
    ctx.drawImage(img, ((BOARD_W - w) / 2) * s, ((BOARD_H - h) / 2) * s, w * s, h * s);
  }

  private polygon(it: Item): Pt[] {
    const a = it.a!, b = it.b!;
    const x1 = Math.min(a.x, b.x), y1 = Math.min(a.y, b.y), x2 = Math.max(a.x, b.x), y2 = Math.max(a.y, b.y), cx = (x1 + x2) / 2, cy = (y1 + y2) / 2;
    const rx = (x2 - x1) / 2, ry = (y2 - y1) / 2;
    const regular = (n: number, rot = -Math.PI / 2) => Array.from({ length: n }, (_, i) => ({ x: cx + rx * Math.cos(rot + (i * 2 * Math.PI) / n), y: cy + ry * Math.sin(rot + (i * 2 * Math.PI) / n) }));
    switch (it.kind) {
      case 'triangle': return [{ x: cx, y: y1 }, { x: x2, y: y2 }, { x: x1, y: y2 }];
      case 'rtriangle': return [{ x: x1, y: y1 }, { x: x1, y: y2 }, { x: x2, y: y2 }];
      case 'diamond': return [{ x: cx, y: y1 }, { x: x2, y: cy }, { x: cx, y: y2 }, { x: x1, y: cy }];
      case 'pentagon': return regular(5);
      case 'hexagon': return regular(6, 0);
      case 'star': return Array.from({ length: 10 }, (_, i) => { const r = i % 2 === 0 ? 1 : 0.42, ang = -Math.PI / 2 + (i * Math.PI) / 5; return { x: cx + rx * r * Math.cos(ang), y: cy + ry * r * Math.sin(ang) }; });
      default: return [];
    }
  }

  private drawItem(ctx: CanvasRenderingContext2D, it: Item, s: number) {
    if (it.kind === 'group') { for (const child of it.children ?? []) this.drawItem(ctx, child, s); return; }
    ctx.save();
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = it.color;
    ctx.fillStyle = it.color;
    ctx.lineWidth = it.width * s;
    ctx.globalCompositeOperation = it.erase ? 'destination-out' : 'source-over';
    ctx.globalAlpha = it.highlight ? 0.32 : 1;
    if (it.dash) ctx.setLineDash([it.width * 3 * s, it.width * 2.2 * s]);
    const fillShape = () => { if (it.fill) { ctx.save(); ctx.globalAlpha = 0.28; ctx.fill(); ctx.restore(); } ctx.stroke(); };
    const head = (from: Pt, to: Pt) => {
      const ang = Math.atan2(to.y - from.y, to.x - from.x), h = (12 + it.width * 2.5) * s;
      ctx.save(); ctx.setLineDash([]);
      ctx.beginPath(); ctx.moveTo(to.x * s, to.y * s);
      ctx.lineTo(to.x * s - h * Math.cos(ang - Math.PI / 7), to.y * s - h * Math.sin(ang - Math.PI / 7));
      ctx.lineTo(to.x * s - h * Math.cos(ang + Math.PI / 7), to.y * s - h * Math.sin(ang + Math.PI / 7));
      ctx.closePath(); ctx.fill(); ctx.restore();
    };
    switch (it.kind) {
      case 'stroke': {
        const pts = it.points!;
        ctx.beginPath();
        if (pts.length === 1) { ctx.arc(pts[0].x * s, pts[0].y * s, (it.width * s) / 2, 0, Math.PI * 2); ctx.fill(); break; }
        ctx.moveTo(pts[0].x * s, pts[0].y * s);
        for (let i = 1; i < pts.length - 1; i++) { const mx = (pts[i].x + pts[i + 1].x) / 2, my = (pts[i].y + pts[i + 1].y) / 2; ctx.quadraticCurveTo(pts[i].x * s, pts[i].y * s, mx * s, my * s); }
        const last = pts[pts.length - 1];
        ctx.lineTo(last.x * s, last.y * s);
        ctx.stroke();
        break;
      }
      case 'line': case 'arrow': case 'darrow': {
        const a = it.a!, b = it.b!;
        ctx.beginPath(); ctx.moveTo(a.x * s, a.y * s); ctx.lineTo(b.x * s, b.y * s); ctx.stroke();
        if (it.kind !== 'line') head(a, b);
        if (it.kind === 'darrow') head(b, a);
        break;
      }
      case 'rect': case 'rrect': {
        const a = it.a!, b = it.b!, x = Math.min(a.x, b.x) * s, y = Math.min(a.y, b.y) * s, w = Math.abs(b.x - a.x) * s, h = Math.abs(b.y - a.y) * s;
        ctx.beginPath();
        if (it.kind === 'rrect') ctx.roundRect(x, y, w, h, Math.min(w, h) * 0.18); else ctx.rect(x, y, w, h);
        fillShape();
        break;
      }
      case 'ellipse': {
        const a = it.a!, b = it.b!;
        ctx.beginPath();
        ctx.ellipse(((a.x + b.x) / 2) * s, ((a.y + b.y) / 2) * s, (Math.abs(b.x - a.x) / 2) * s, (Math.abs(b.y - a.y) / 2) * s, 0, 0, Math.PI * 2);
        fillShape();
        break;
      }
      case 'triangle': case 'rtriangle': case 'diamond': case 'pentagon': case 'hexagon': case 'star': {
        const pts = this.polygon(it);
        ctx.beginPath(); pts.forEach((p, i) => (i ? ctx.lineTo(p.x * s, p.y * s) : ctx.moveTo(p.x * s, p.y * s))); ctx.closePath();
        fillShape();
        break;
      }
      case 'text': {
        const size = it.size ?? 24;
        ctx.font = `600 ${size * s}px Inter, Segoe UI, sans-serif`;
        ctx.textBaseline = 'middle';
        (it.text ?? '').split('\n').forEach((line, i) => ctx.fillText(line, it.a!.x * s, (it.a!.y + i * size * 1.2) * s));
        break;
      }
      case 'stamp': {
        const size = it.size ?? 48;
        ctx.font = `700 ${size * s}px Segoe UI Symbol, Segoe UI Emoji, sans-serif`;
        ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
        ctx.fillText(it.text ?? '✔', it.a!.x * s, it.a!.y * s);
        break;
      }
      case 'sticky': {
        const x = it.a!.x * s, y = it.a!.y * s, w = (it.w ?? 260) * s, h = (it.h ?? 180) * s, size = (it.size ?? 24) * s;
        ctx.shadowColor = 'rgba(0,0,0,.22)'; ctx.shadowBlur = 12 * s; ctx.shadowOffsetY = 4 * s;
        ctx.fillStyle = it.color; ctx.fillRect(x, y, w, h);
        ctx.shadowColor = 'transparent';
        ctx.fillStyle = '#1f2937'; ctx.font = `500 ${size}px Inter, Segoe UI, sans-serif`; ctx.textBaseline = 'top';
        const words = (it.text ?? '').split(/\s+/); let line = '', ly = y + 12 * s;
        for (const word of words) {
          const test = line ? line + ' ' + word : word;
          if (ctx.measureText(test).width > w - 24 * s && line) { ctx.fillText(line, x + 12 * s, ly); line = word; ly += size * 1.25; }
          else line = test;
          if (ly > y + h - size) break;
        }
        if (line && ly <= y + h - size) ctx.fillText(line, x + 12 * s, ly);
        break;
      }
      case 'image': {
        if (it.img?.complete) ctx.drawImage(it.img, it.a!.x * s, it.a!.y * s, it.w! * s, it.h! * s);
        break;
      }
    }
    ctx.restore();
  }

  private drawLaser(ctx: CanvasRenderingContext2D, s: number, trail: { x: number; y: number; t: number }[], rgb: string) {
    const now = performance.now();
    const pts = trail.filter(p => now - p.t < 700);
    trail.length = 0; trail.push(...pts);
    if (!pts.length) return;
    ctx.save();
    ctx.lineCap = 'round'; ctx.lineJoin = 'round';
    for (let i = 1; i < pts.length; i++) {
      const a = pts[i - 1], b = pts[i], alpha = Math.max(0, 1 - (now - b.t) / 700);
      ctx.strokeStyle = `rgba(${rgb}, ${alpha * 0.85})`;
      ctx.lineWidth = 6 * s * (0.4 + alpha * 0.6) * 2;
      ctx.beginPath(); ctx.moveTo(a.x * s, a.y * s); ctx.lineTo(b.x * s, b.y * s); ctx.stroke();
    }
    const head = pts[pts.length - 1];
    ctx.fillStyle = `rgb(${rgb})`; ctx.shadowColor = `rgb(${rgb})`; ctx.shadowBlur = 16 * s;
    ctx.beginPath(); ctx.arc(head.x * s, head.y * s, 9 * s, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  }

  private runLaser() {
    cancelAnimationFrame(this.laserLoop);
    const tick = () => { this.render(); if (this.laser.length || this.remoteLaser.length) this.laserLoop = requestAnimationFrame(tick); };
    this.laserLoop = requestAnimationFrame(tick);
  }

  private pt(e: PointerEvent): Pt {
    const r = this.canvas.getBoundingClientRect();
    return { x: ((e.clientX - r.left) / r.width) * BOARD_W, y: ((e.clientY - r.top) / r.height) * BOARD_H };
  }
}
