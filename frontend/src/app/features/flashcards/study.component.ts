import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { Deck, Flashcard, FlashcardsApi, Rating, speak } from '../../data/flashcards.api';
import { IconComponent } from '../../shared/icon.component';

/** Study session: flip each card, say how well you knew it, and the card comes back at the right time. Can read cards aloud. */
@Component({
  selector: 'app-flashcard-study',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="study" [class.kid]="kid()">
      @if (current(); as c) {
        <div class="top">
          <span class="small muted">{{ index() + 1 }} / {{ queue().length }}</span>
          <div class="prog"><span [style.width.%]="(index() / queue().length) * 100"></span></div>
          @if (stars()) { <span class="stars">⭐ {{ stars() }}</span> }
        </div>
        <button type="button" class="card3d" [class.flipped]="flipped()" (click)="flip()" aria-live="polite">
          <div class="face front">
            @if (c.imageUrl) { <img [src]="c.imageUrl" alt="" /> }
            <span class="text">{{ c.front }}</span>
            <span class="hint">{{ kid() ? 'Tap to turn over' : 'Click or press Space to show the answer' }}</span>
          </div>
          <div class="face back">
            <span class="text">{{ c.back }}</span>
          </div>
        </button>
        <div class="speak">
          <button class="btn btn-ghost btn-sm" type="button" (click)="say(flipped() ? c.back : c.front)"><app-icon name="volume-2" [size]="16" /> Read aloud</button>
        </div>
        @if (flipped()) {
          @if (kid()) {
            <div class="rate kidrate">
              <button type="button" class="again" (click)="rate('AGAIN')">🤔<span>Not yet</span></button>
              <button type="button" class="good" (click)="rate('GOOD')">😀<span>I knew it!</span></button>
            </div>
          } @else {
            <div class="rate">
              <button type="button" class="again" (click)="rate('AGAIN')"><strong>Again</strong><span>1 min</span></button>
              <button type="button" class="hard" (click)="rate('HARD')"><strong>Hard</strong><span>sooner</span></button>
              <button type="button" class="good" (click)="rate('GOOD')"><strong>Good</strong><span>{{ next(c, 1) }}</span></button>
              <button type="button" class="easy" (click)="rate('EASY')"><strong>Easy</strong><span>{{ next(c, 2) }}</span></button>
            </div>
          }
        }
      } @else if (queue().length) {
        <div class="done">
          <span class="big">{{ kid() ? '🎉' : '✅' }}</span>
          <h2>{{ kid() ? 'Well done!' : 'Session complete' }}</h2>
          <p class="muted">You went through {{ queue().length }} card{{ queue().length === 1 ? '' : 's' }}{{ stars() ? ' and earned ' + stars() + ' star' + (stars() === 1 ? '' : 's') : '' }}.</p>
          <div class="row" style="gap:8px;justify-content:center">
            <button class="btn btn-primary" type="button" (click)="restart()">Study again</button>
            <button class="btn btn-ghost" type="button" (click)="closed.emit()">Done</button>
          </div>
        </div>
      } @else {
        <div class="done"><span class="big">🌟</span><h2>Nothing to study right now</h2>
          <p class="muted">All cards are learned for today. Come back later, or practise them all anyway.</p>
          <div class="row" style="gap:8px;justify-content:center">
            <button class="btn btn-primary" type="button" (click)="load(true)">Practise all cards</button>
            <button class="btn btn-ghost" type="button" (click)="closed.emit()">Back</button></div></div>
      }
    </div>
  `,
  host: { '(document:keydown)': 'key($event)' },
  styles: [`
    .study { display: flex; flex-direction: column; gap: 14px; max-width: 640px; margin: 0 auto; }
    .top { display: flex; align-items: center; gap: 12px; }
    .prog { flex: 1; height: 6px; border-radius: 999px; background: var(--surface-3); overflow: hidden; }
    .prog span { display: block; height: 100%; background: var(--primary); transition: width .3s; }
    .stars { font-weight: 700; }
    .card3d { position: relative; height: 320px; perspective: 1200px; border: 0; background: none; padding: 0; cursor: pointer; font: inherit; color: inherit; }
    .face { position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 14px; padding: 24px;
      border-radius: 20px; background: var(--surface); border: 1px solid var(--border); box-shadow: var(--shadow-md, 0 8px 24px rgba(0,0,0,.08));
      backface-visibility: hidden; transition: transform .5s; text-align: center; }
    .back { transform: rotateY(180deg); background: var(--primary-soft); }
    .flipped .front { transform: rotateY(180deg); } .flipped .back { transform: rotateY(360deg); }
    .text { font-size: 1.6rem; font-weight: 700; line-height: 1.3; white-space: pre-wrap; }
    .face img { max-height: 150px; max-width: 80%; object-fit: contain; border-radius: 12px; }
    .hint { font-size: .78rem; color: var(--text-faint); position: absolute; bottom: 14px; }
    .speak { display: flex; justify-content: center; }
    .rate { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; }
    .rate button { display: flex; flex-direction: column; align-items: center; gap: 2px; padding: 10px; border-radius: 12px; border: 1px solid var(--border);
      background: var(--surface); color: var(--text); cursor: pointer; font: inherit; }
    .rate span { font-size: .72rem; color: var(--text-muted); }
    .rate .again { border-color: var(--danger); } .rate .hard { border-color: var(--warning); } .rate .good { border-color: var(--success); } .rate .easy { border-color: var(--accent); }
    .done { text-align: center; padding: 30px 10px; display: flex; flex-direction: column; gap: 8px; }
    .big { font-size: 3.4rem; }
    .kid .card3d { height: 380px; }
    .kid .text { font-size: 2.6rem; }
    .kid .face img { max-height: 210px; }
    .kidrate { grid-template-columns: 1fr 1fr; }
    .kidrate button { font-size: 2.6rem; padding: 14px; border-width: 3px; border-radius: 20px; }
    .kidrate span { font-size: 1rem; font-weight: 700; color: var(--text); }
  `],
})
export class FlashcardStudyComponent {
  private api = inject(FlashcardsApi);
  readonly deck = input.required<Deck>();
  readonly kid = input(false);
  readonly closed = output<void>();
  readonly earned = output<number>();
  protected readonly queue = signal<Flashcard[]>([]);
  protected readonly index = signal(0);
  protected readonly flipped = signal(false);
  protected readonly stars = signal(0);
  protected readonly current = computed(() => this.queue()[this.index()] ?? null);
  private busy = false;

  ngOnInit() { this.load(false); }

  load(all: boolean) {
    this.api.study(this.deck().id, this.kid() ? 10 : 20, all).subscribe(q => {
      this.queue.set(all ? this.shuffle(q) : q);
      this.index.set(0);
      this.flipped.set(false);
      if (this.kid() && q[0]) setTimeout(() => this.say(q[0].front), 300);
    });
  }

  protected restart() { this.stars.set(0); this.load(true); }

  protected flip() {
    this.flipped.set(!this.flipped());
    const c = this.current();
    if (c && this.kid() && this.flipped()) this.say(c.back);
  }

  protected rate(r: Rating) {
    const c = this.current();
    if (!c || this.busy) return;
    this.busy = true;
    this.api.review(c.id, r).subscribe({
      next: res => {
        this.busy = false;
        if (res.starsEarned) { this.stars.update(s => s + res.starsEarned); this.earned.emit(res.starsEarned); }
        this.flipped.set(false);
        this.index.update(i => i + 1);
        const n = this.current();
        if (n && this.kid()) setTimeout(() => this.say(n.front), 350);
      },
      error: () => { this.busy = false; },
    });
  }

  protected say(text: string) { speak(text, this.deck().language || 'en-GB', this.kid() ? 0.8 : 0.95); }

  protected next(c: Flashcard, step: number) {
    const box = Math.min((c.box ?? 0) + step, 5);
    return ['10 min', '1 day', '3 days', '1 week', '2 weeks', '1 month'][box];
  }

  protected key(e: KeyboardEvent) {
    if (!this.current() || (e.target as HTMLElement)?.tagName === 'INPUT' || (e.target as HTMLElement)?.tagName === 'TEXTAREA') return;
    if (e.code === 'Space') { e.preventDefault(); this.flip(); }
    if (this.flipped()) {
      const map: Record<string, Rating> = { Digit1: 'AGAIN', Digit2: 'HARD', Digit3: 'GOOD', Digit4: 'EASY' };
      if (map[e.code]) this.rate(this.kid() && map[e.code] !== 'AGAIN' ? 'GOOD' : map[e.code]);
    }
  }

  private shuffle<T>(a: T[]) { const b = [...a]; for (let i = b.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [b[i], b[j]] = [b[j], b[i]]; } return b; }
}
