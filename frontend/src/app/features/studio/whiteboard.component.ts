import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, ElementRef, HostListener, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { IconComponent } from '../../shared/icon.component';

export type Tool = 'pen' | 'highlighter' | 'eraser' | 'line' | 'arrow' | 'rect' | 'ellipse' | 'text' | 'laser';
export type Background = 'white' | 'grid' | 'lined' | 'chalk';
interface Pt { x: number; y: number; }
interface Item {
  kind: 'stroke' | 'line' | 'arrow' | 'rect' | 'ellipse' | 'text' | 'image' | 'group';
  color: string; width: number; points?: Pt[]; a?: Pt; b?: Pt; text?: string; size?: number;
  erase?: boolean; highlight?: boolean; img?: HTMLImageElement; w?: number; h?: number; children?: Item[];
}
/** slide = an imported slide/picture shown behind the ink (annotate on top of it). */
interface Page { items: Item[]; redo: Item[]; background: Background; slide?: HTMLImageElement; }

/** Logical board size: everything is stored in these units so drawings stay sharp at any screen size. */
export const BOARD_W = 1600;
export const BOARD_H = 900;
const COLORS = ['#111827', '#ffffff', '#ef4444', '#f97316', '#eab308', '#22c55e', '#0ea5e9', '#6366f1', '#a855f7', '#ec4899'];
const WIDTHS = [2, 4, 8, 14];

/**
 * Teaching whiteboard: pen, highlighter, eraser, shapes, text, images, laser pointer, pages, undo/redo and PNG export.
 * Works with mouse, touch and stylus (pointer events). The visible canvas can be captured by the recorder.
 */
@Component({
  selector: 'app-whiteboard',
  imports: [FormsModule, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wb" #root [class.fs]="fullscreen()">
      <div class="bar" role="toolbar" aria-label="Whiteboard tools">
        <div class="grp">
          @for (t of tools; track t.id) {
            <button type="button" class="tb" [class.on]="tool() === t.id" (click)="setTool(t.id)" [title]="t.label + ' (' + t.key + ')'" [attr.aria-label]="t.label">
              <app-icon [name]="t.icon" [size]="18" /></button>
          }
          <label class="tb" title="Insert image" aria-label="Insert image"><app-icon name="image-plus" [size]="18" />
            <input type="file" accept="image/*" hidden (change)="insertImage($event)" /></label>
        </div>
        <div class="grp">
          <label class="tb wide" title="Import slides: pick one or more images (e.g. PowerPoint → File → Export → PNG); each becomes a page">
            <app-icon name="presentation" [size]="16" /> Slides
            <input type="file" accept="image/*" multiple hidden (change)="importSlides($event)" /></label>
          <select class="bg" (change)="insertTemplate($any($event.target).value); $any($event.target).value = ''" aria-label="Insert template">
            <option value="">Templates…</option>
            <option value="axes">Graph axes</option><option value="numberline">Number line</option><option value="table">Table 3 × 3</option>
            <option value="triangle">Triangle ABC</option><option value="circle">Circle with radius</option>
          </select>
        </div>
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
          <button type="button" class="tb" (click)="clearPage()" title="Clear page" aria-label="Clear page"><app-icon name="eraser" [size]="18" /></button>
        </div>
        <div class="grp">
          <select class="bg" [ngModel]="background()" (ngModelChange)="setBackground($event)" aria-label="Background">
            <option value="white">White</option><option value="grid">Grid</option><option value="lined">Lined</option><option value="chalk">Chalkboard</option>
          </select>
          <button type="button" class="tb" (click)="toggleFullscreen()" [title]="fullscreen() ? 'Exit full screen' : 'Full screen'" aria-label="Full screen">
            <app-icon [name]="fullscreen() ? 'minimize' : 'maximize'" [size]="18" /></button>
        </div>
      </div>

      <div class="stage" #stage>
        <canvas #canvas class="canvas" [class]="'canvas cur-' + tool()"
                (pointerdown)="down($event)" (pointermove)="move($event)" (pointerup)="up($event)" (pointercancel)="up($event)" (pointerleave)="leave()"></canvas>
        @if (textAt(); as t) {
          <input #textInput class="text-in" [style.left.px]="t.sx" [style.top.px]="t.sy" [style.color]="color()" [style.font-size.px]="fontPx()"
                 [(ngModel)]="textValue" (keydown.enter)="commitText()" (keydown.escape)="textAt.set(null)" (blur)="commitText()" placeholder="Type…" />
        }
      </div>

      <div class="pages">
        <button type="button" class="tb" (click)="go(-1)" [disabled]="pageIndex() === 0" aria-label="Previous page"><app-icon name="chevron-left" [size]="18" /></button>
        <span class="small">Page {{ pageIndex() + 1 }} / {{ pageCount() }}</span>
        <button type="button" class="tb" (click)="go(1)" [disabled]="pageIndex() >= pageCount() - 1" aria-label="Next page"><app-icon name="chevron-right" [size]="18" /></button>
        <button type="button" class="tb" (click)="addPage()" title="New page" aria-label="New page"><app-icon name="file-plus" [size]="18" /></button>
        <button type="button" class="tb" (click)="deletePage()" [disabled]="pageCount() < 2" title="Delete page" aria-label="Delete page"><app-icon name="trash-2" [size]="17" /></button>
        <span class="spacer"></span>
        <button type="button" class="tb wide" (click)="downloadPng()" title="Download this page as PNG"><app-icon name="download" [size]="16" /> PNG</button>
      </div>
    </div>
  `,
  styles: [`
    :host { display: block; }
    .wb { display: flex; flex-direction: column; gap: 8px; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); padding: 10px; }
    .wb.fs { position: fixed; inset: 0; z-index: 1000; border-radius: 0; }
    .bar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .grp { display: flex; gap: 3px; align-items: center; padding: 3px; border-radius: 10px; background: var(--surface-2); }
    .tb { width: 36px; height: 36px; border: 0; border-radius: 8px; background: transparent; color: var(--text); display: grid; place-items: center; cursor: pointer; }
    .tb.wide { width: auto; padding: 0 10px; display: inline-flex; gap: 6px; font-weight: 600; font-size: .82rem; }
    .tb:hover:not(:disabled) { background: var(--surface-3); }
    .tb.on { background: var(--primary); color: var(--primary-text); }
    .tb:disabled { opacity: .35; cursor: default; }
    .dot { border-radius: 50%; background: currentColor; display: block; }
    .colors { padding: 5px 6px; gap: 5px; }
    .sw { width: 22px; height: 22px; border-radius: 50%; border: 2px solid var(--border); cursor: pointer; padding: 0; }
    .sw.on { outline: 2px solid var(--primary); outline-offset: 2px; }
    .pick { width: 26px; height: 26px; border: 0; padding: 0; background: none; cursor: pointer; }
    .bg { height: 36px; border-radius: 8px; border: 1px solid var(--border); background: var(--surface); color: var(--text); padding: 0 8px; }
    .stage { position: relative; flex: 1; min-height: 0; display: grid; place-items: center; }
    .canvas { width: 100%; aspect-ratio: 16 / 9; max-height: 100%; border-radius: 10px; box-shadow: inset 0 0 0 1px var(--border); touch-action: none; display: block; background: #fff; }
    .wb.fs .canvas { width: auto; height: 100%; max-width: 100%; }
    .cur-pen, .cur-highlighter, .cur-line, .cur-arrow, .cur-rect, .cur-ellipse { cursor: crosshair; }
    .cur-eraser { cursor: cell; } .cur-text { cursor: text; } .cur-laser { cursor: none; }
    .text-in { position: absolute; min-width: 160px; border: 1px dashed var(--primary); background: rgba(255,255,255,.85); outline: none; padding: 2px 6px; font-family: inherit; font-weight: 600; transform: translateY(-50%); }
    .pages { display: flex; align-items: center; gap: 6px; }
  `],
})
export class WhiteboardComponent implements AfterViewInit {
  private readonly canvasRef = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly stageRef = viewChild.required<ElementRef<HTMLDivElement>>('stage');
  private readonly rootRef = viewChild.required<ElementRef<HTMLDivElement>>('root');
  private readonly textInput = viewChild<ElementRef<HTMLInputElement>>('textInput');

  protected readonly tools: { id: Tool; label: string; icon: string; key: string }[] = [
    { id: 'pen', label: 'Pen', icon: 'pen-line', key: 'P' }, { id: 'highlighter', label: 'Highlighter', icon: 'highlighter', key: 'H' },
    { id: 'eraser', label: 'Eraser', icon: 'eraser', key: 'E' }, { id: 'line', label: 'Line', icon: 'minus', key: 'L' },
    { id: 'arrow', label: 'Arrow', icon: 'move-up-right', key: 'A' }, { id: 'rect', label: 'Rectangle', icon: 'square', key: 'R' },
    { id: 'ellipse', label: 'Ellipse', icon: 'circle', key: 'O' }, { id: 'text', label: 'Text', icon: 'type', key: 'T' },
    { id: 'laser', label: 'Laser pointer', icon: 'mouse-pointer-click', key: 'K' },
  ];
  protected readonly colors = COLORS;
  protected readonly widths = WIDTHS;

  readonly tool = signal<Tool>('pen');
  readonly color = signal('#111827');
  readonly width = signal(4);
  readonly fullscreen = signal(false);
  private readonly pages = signal<Page[]>([{ items: [], redo: [], background: 'white' }]);
  readonly pageIndex = signal(0);
  readonly pageCount = computed(() => this.pages().length);
  readonly background = computed(() => this.pages()[this.pageIndex()].background);
  protected readonly canUndo = signal(false);
  protected readonly canRedo = signal(false);
  protected readonly textAt = signal<{ x: number; y: number; sx: number; sy: number } | null>(null);
  protected readonly fontPx = computed(() => (16 + this.width() * 3) * this.scale());
  protected textValue = '';

  private ink = document.createElement('canvas');
  private current: Item | null = null;
  private laser: { x: number; y: number; t: number }[] = [];
  private laserLoop = 0;
  private dpr = 1;
  private readonly scale = signal(1);
  private resizeObs?: ResizeObserver;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.resizeObs?.disconnect(); cancelAnimationFrame(this.laserLoop); });
  }

  ngAfterViewInit() {
    this.resizeObs = new ResizeObserver(() => this.resize());
    this.resizeObs.observe(this.stageRef().nativeElement);
    this.resize();
    document.addEventListener('fullscreenchange', () => { this.fullscreen.set(!!document.fullscreenElement); setTimeout(() => this.resize(), 50); });
  }

  /** The canvas that shows the board (used by the recorder). */
  get canvas(): HTMLCanvasElement { return this.canvasRef().nativeElement; }

  // ---------------------------------------------------------------- tools & pages
  setTool(t: Tool) { this.commitText(); this.tool.set(t); }
  setBackground(b: Background) {
    this.pages.update(ps => ps.map((p, i) => (i === this.pageIndex() ? { ...p, background: b } : p)));
    if (b === 'chalk' && this.color() === '#111827') this.color.set('#ffffff');
    if (b !== 'chalk' && this.color() === '#ffffff') this.color.set('#111827');
    this.render();
  }
  addPage() {
    this.pages.update(ps => [...ps.slice(0, this.pageIndex() + 1), { items: [], redo: [], background: this.background() }, ...ps.slice(this.pageIndex() + 1)]);
    this.pageIndex.update(i => i + 1);
    this.afterChange();
  }
  deletePage() {
    if (this.pageCount() < 2 || !confirm('Delete this page?')) return;
    const i = this.pageIndex();
    this.pages.update(ps => ps.filter((_, x) => x !== i));
    this.pageIndex.set(Math.max(0, i - 1));
    this.afterChange();
  }
  go(step: number) { this.commitText(); this.pageIndex.set(Math.min(this.pageCount() - 1, Math.max(0, this.pageIndex() + step))); this.afterChange(); }
  undo() { const p = this.page(); const it = p.items.pop(); if (it) p.redo.push(it); this.afterChange(); }
  redo() { const p = this.page(); const it = p.redo.pop(); if (it) p.items.push(it); this.afterChange(); }
  clearPage() {
    const p = this.page();
    if (!p.items.length || !confirm('Clear everything on this page?')) return;
    p.redo = [...p.items].reverse();
    p.items = [];
    this.afterChange();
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
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      const s = Math.min((BOARD_W * 0.7) / img.width, (BOARD_H * 0.7) / img.height, 1);
      const w = img.width * s, h = img.height * s;
      this.push({ kind: 'image', color: '', width: 0, img, a: { x: (BOARD_W - w) / 2, y: (BOARD_H - h) / 2 }, w, h });
    };
    img.src = url;
  }

  /** Each picked image becomes a page (slide) to annotate; fills the current page first if it is empty. */
  importSlides(e: Event) {
    const files = Array.from((e.target as HTMLInputElement).files ?? []).filter(f => f.type.startsWith('image/'))
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
    (e.target as HTMLInputElement).value = '';
    if (!files.length) return;
    Promise.all(files.map(file => new Promise<HTMLImageElement>((res, rej) => {
      const img = new Image();
      img.onload = () => res(img);
      img.onerror = rej;
      img.src = URL.createObjectURL(file);
    }))).then(imgs => {
      const pages = [...this.pages()];
      let at = this.pageIndex();
      const cur = pages[at];
      const startEmpty = !cur.items.length && !cur.slide;
      imgs.forEach((img, i) => {
        const page: Page = { items: [], redo: [], background: 'white', slide: img };
        if (i === 0 && startEmpty) pages[at] = page;
        else pages.splice(++at, 0, page);
      });
      this.pages.set(pages);
      this.pageIndex.set(startEmpty ? this.pageIndex() : this.pageIndex() + 1);
      this.afterChange();
    });
  }

  /** Ready-made drawings for maths/science lessons (one undo removes the whole template). */
  insertTemplate(name: string) {
    if (!name) return;
    const c = this.background() === 'chalk' ? '#ffffff' : '#111827', w = 3;
    const L = (x1: number, y1: number, x2: number, y2: number, kind: Item['kind'] = 'line', width = w): Item => ({ kind, color: c, width, a: { x: x1, y: y1 }, b: { x: x2, y: y2 } });
    const T = (x: number, y: number, text: string, size = 26): Item => ({ kind: 'text', color: c, width: w, a: { x, y }, text, size });
    const kids: Item[] = [];
    if (name === 'axes') {
      kids.push(L(200, 450, 1400, 450, 'arrow'), L(800, 820, 800, 80, 'arrow'));
      for (let x = 250; x <= 1350; x += 50) if (x !== 800) kids.push(L(x, 442, x, 458, 'line', 2));
      for (let y = 100; y <= 800; y += 50) if (y !== 450) kids.push(L(792, y, 808, y, 'line', 2));
      kids.push(T(1410, 480, 'x'), T(815, 85, 'y'), T(770, 478, '0', 22));
    } else if (name === 'numberline') {
      kids.push(L(800, 450, 1460, 450, 'arrow'), L(800, 450, 140, 450, 'arrow'));
      for (let n = -10; n <= 10; n++) {
        const x = 800 + n * 60;
        kids.push(L(x, 435, x, 465, 'line', 2));
        if (n % 2 === 0) kids.push(T(x - (n < 0 ? 14 : 7), 495, String(n), 22));
      }
    } else if (name === 'table') {
      const x0 = 400, y0 = 250, W = 800, H = 400;
      for (let i = 0; i <= 3; i++) kids.push(L(x0, y0 + (H / 3) * i, x0 + W, y0 + (H / 3) * i), L(x0 + (W / 3) * i, y0, x0 + (W / 3) * i, y0 + H));
    } else if (name === 'triangle') {
      kids.push(L(800, 200, 500, 700), L(500, 700, 1100, 700), L(1100, 700, 800, 200), T(790, 175, 'A'), T(465, 715, 'B'), T(1112, 715, 'C'));
    } else if (name === 'circle') {
      kids.push({ kind: 'ellipse', color: c, width: w, a: { x: 550, y: 200 }, b: { x: 1050, y: 700 } }, L(800, 450, 1050, 450),
        { kind: 'ellipse', color: c, width: 8, a: { x: 797, y: 447 }, b: { x: 803, y: 453 } }, T(910, 425, 'r'), T(770, 480, 'O', 22));
    }
    if (kids.length) this.push({ kind: 'group', color: c, width: w, children: kids });
  }

  /** PNG of a page at board resolution. */
  pageBlob(index = this.pageIndex()): Promise<Blob> {
    const c = document.createElement('canvas');
    c.width = BOARD_W;
    c.height = BOARD_H;
    const ink = document.createElement('canvas');
    ink.width = BOARD_W;
    ink.height = BOARD_H;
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

  // ---------------------------------------------------------------- pointer input
  protected down(e: PointerEvent) {
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    const p = this.pt(e);
    const t = this.tool();
    if (t === 'text') { this.startText(e, p); return; }
    this.canvas.setPointerCapture(e.pointerId);
    if (t === 'laser') { this.laser.push({ ...p, t: performance.now() }); this.runLaser(); return; }
    const color = this.color(), w = this.width();
    if (t === 'pen' || t === 'highlighter' || t === 'eraser') {
      this.current = { kind: 'stroke', color, width: t === 'highlighter' ? w * 4 : t === 'eraser' ? w * 5 : w, points: [p],
        erase: t === 'eraser', highlight: t === 'highlighter' };
    } else {
      this.current = { kind: t as Item['kind'], color, width: w, a: p, b: p };
    }
    this.render();
  }

  protected move(e: PointerEvent) {
    const t = this.tool();
    if (t === 'laser') {
      if (e.buttons || e.pointerType === 'mouse') { this.laser.push({ ...this.pt(e), t: performance.now() }); this.runLaser(); }
      return;
    }
    if (!this.current) return;
    const events = (e as PointerEvent & { getCoalescedEvents?: () => PointerEvent[] }).getCoalescedEvents?.() ?? [e];
    if (this.current.kind === 'stroke') for (const ev of events) this.current.points!.push(this.pt(ev));
    else this.current.b = this.pt(e);
    this.render();
  }

  protected up(e: PointerEvent) {
    if (this.canvas.hasPointerCapture?.(e.pointerId)) this.canvas.releasePointerCapture(e.pointerId);
    if (!this.current) return;
    const it = this.current;
    this.current = null;
    const tiny = it.kind === 'stroke' ? false : Math.hypot(it.b!.x - it.a!.x, it.b!.y - it.a!.y) < 3;
    if (!tiny) this.push(it); else this.render();
  }

  protected leave() { if (this.tool() === 'laser') this.runLaser(); }

  private startText(e: PointerEvent, p: Pt) {
    this.commitText();
    const rect = this.canvas.getBoundingClientRect();
    const stage = this.stageRef().nativeElement.getBoundingClientRect();
    this.textValue = '';
    this.textAt.set({ x: p.x, y: p.y, sx: e.clientX - stage.left, sy: e.clientY - stage.top });
    void rect;
    setTimeout(() => this.textInput()?.nativeElement.focus(), 0);
  }

  protected commitText() {
    const t = this.textAt();
    if (!t) return;
    const value = this.textValue.trim();
    this.textAt.set(null);
    if (value) this.push({ kind: 'text', color: this.color(), width: this.width(), a: { x: t.x, y: t.y }, text: value, size: 16 + this.width() * 3 });
  }

  @HostListener('window:keydown', ['$event'])
  protected keys(e: KeyboardEvent) {
    const target = e.target as HTMLElement;
    if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT' || target.isContentEditable)) return;
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') { e.preventDefault(); e.shiftKey ? this.redo() : this.undo(); return; }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'y') { e.preventDefault(); this.redo(); return; }
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    if (!this.current && (e.key === 'PageDown' || e.key === 'ArrowRight')) { e.preventDefault(); this.go(1); return; }
    if (!this.current && (e.key === 'PageUp' || e.key === 'ArrowLeft')) { e.preventDefault(); this.go(-1); return; }
    const t = this.tools.find(x => x.key.toLowerCase() === e.key.toLowerCase());
    if (t) this.setTool(t.id);
  }

  // ---------------------------------------------------------------- rendering
  private page(): Page { return this.pages()[this.pageIndex()]; }

  private push(it: Item) {
    const p = this.page();
    p.items.push(it);
    p.redo = [];
    this.afterChange();
  }

  private afterChange() {
    const p = this.page();
    this.canUndo.set(p.items.length > 0);
    this.canRedo.set(p.redo.length > 0);
    this.render();
  }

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
    if (!c.width) return;
    const s = c.width / BOARD_W;
    const ctx = c.getContext('2d')!;
    this.paintBackground(ctx, this.background(), s);
    this.paintSlide(ctx, this.page(), s);
    const ictx = this.ink.getContext('2d')!;
    ictx.clearRect(0, 0, this.ink.width, this.ink.height);
    for (const it of this.page().items) this.drawItem(ictx, it, s);
    if (this.current) this.drawItem(ictx, this.current, s);
    ctx.drawImage(this.ink, 0, 0);
    this.drawLaser(ctx, s);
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
  }

  /** Imported slide, fitted inside the board (letterboxed). */
  private paintSlide(ctx: CanvasRenderingContext2D, p: Page, s: number) {
    const img = p.slide;
    if (!img || !img.complete || !img.naturalWidth) return;
    const k = Math.min(BOARD_W / img.naturalWidth, BOARD_H / img.naturalHeight);
    const w = img.naturalWidth * k, h = img.naturalHeight * k;
    ctx.drawImage(img, ((BOARD_W - w) / 2) * s, ((BOARD_H - h) / 2) * s, w * s, h * s);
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
    switch (it.kind) {
      case 'stroke': {
        const pts = it.points!;
        ctx.beginPath();
        if (pts.length === 1) { ctx.arc(pts[0].x * s, pts[0].y * s, (it.width * s) / 2, 0, Math.PI * 2); ctx.fill(); break; }
        ctx.moveTo(pts[0].x * s, pts[0].y * s);
        for (let i = 1; i < pts.length - 1; i++) {
          const mx = (pts[i].x + pts[i + 1].x) / 2, my = (pts[i].y + pts[i + 1].y) / 2;
          ctx.quadraticCurveTo(pts[i].x * s, pts[i].y * s, mx * s, my * s);
        }
        const last = pts[pts.length - 1];
        ctx.lineTo(last.x * s, last.y * s);
        ctx.stroke();
        break;
      }
      case 'line': case 'arrow': {
        const a = it.a!, b = it.b!;
        ctx.beginPath(); ctx.moveTo(a.x * s, a.y * s); ctx.lineTo(b.x * s, b.y * s); ctx.stroke();
        if (it.kind === 'arrow') {
          const ang = Math.atan2(b.y - a.y, b.x - a.x), head = (12 + it.width * 2.5) * s;
          ctx.beginPath();
          ctx.moveTo(b.x * s, b.y * s);
          ctx.lineTo(b.x * s - head * Math.cos(ang - Math.PI / 7), b.y * s - head * Math.sin(ang - Math.PI / 7));
          ctx.lineTo(b.x * s - head * Math.cos(ang + Math.PI / 7), b.y * s - head * Math.sin(ang + Math.PI / 7));
          ctx.closePath(); ctx.fill();
        }
        break;
      }
      case 'rect': {
        const a = it.a!, b = it.b!;
        ctx.strokeRect(Math.min(a.x, b.x) * s, Math.min(a.y, b.y) * s, Math.abs(b.x - a.x) * s, Math.abs(b.y - a.y) * s);
        break;
      }
      case 'ellipse': {
        const a = it.a!, b = it.b!;
        ctx.beginPath();
        ctx.ellipse(((a.x + b.x) / 2) * s, ((a.y + b.y) / 2) * s, (Math.abs(b.x - a.x) / 2) * s, (Math.abs(b.y - a.y) / 2) * s, 0, 0, Math.PI * 2);
        ctx.stroke();
        break;
      }
      case 'text': {
        ctx.font = `600 ${(it.size ?? 24) * s}px Inter, Segoe UI, sans-serif`;
        ctx.textBaseline = 'middle';
        ctx.fillText(it.text ?? '', it.a!.x * s, it.a!.y * s);
        break;
      }
      case 'image': {
        if (it.img?.complete) ctx.drawImage(it.img, it.a!.x * s, it.a!.y * s, it.w! * s, it.h! * s);
        break;
      }
    }
    ctx.restore();
  }

  private drawLaser(ctx: CanvasRenderingContext2D, s: number) {
    const now = performance.now();
    this.laser = this.laser.filter(p => now - p.t < 700);
    if (!this.laser.length) return;
    ctx.save();
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    for (let i = 1; i < this.laser.length; i++) {
      const a = this.laser[i - 1], b = this.laser[i];
      const alpha = Math.max(0, 1 - (now - b.t) / 700);
      ctx.strokeStyle = `rgba(239, 68, 68, ${alpha * 0.85})`;
      ctx.lineWidth = 6 * s * (0.4 + alpha * 0.6) * 2;
      ctx.beginPath(); ctx.moveTo(a.x * s, a.y * s); ctx.lineTo(b.x * s, b.y * s); ctx.stroke();
    }
    const head = this.laser[this.laser.length - 1];
    ctx.fillStyle = '#ef4444';
    ctx.shadowColor = '#ef4444';
    ctx.shadowBlur = 16 * s;
    ctx.beginPath(); ctx.arc(head.x * s, head.y * s, 9 * s, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  }

  private runLaser() {
    cancelAnimationFrame(this.laserLoop);
    const tick = () => {
      this.render();
      if (this.laser.length) this.laserLoop = requestAnimationFrame(tick);
    };
    this.laserLoop = requestAnimationFrame(tick);
  }

  private pt(e: PointerEvent): Pt {
    const r = this.canvas.getBoundingClientRect();
    return { x: ((e.clientX - r.left) / r.width) * BOARD_W, y: ((e.clientY - r.top) / r.height) * BOARD_H };
  }
}
