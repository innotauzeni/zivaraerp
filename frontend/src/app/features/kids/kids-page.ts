import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Deck, FlashcardsApi, Stars, speak } from '../../data/flashcards.api';
import { LearningApi } from '../../data/learning.api';
import { FlashcardStudyComponent } from '../flashcards/study.component';

/** A picture card used by the games: a word to hear and a picture (emoji or image) to see. */
interface PlayCard { word: string; picture: string | null; image: string | null; }
interface PlayDeck { id: string; title: string; emoji: string; lang: string; cards: PlayCard[]; server?: Deck; }

const STARTER: PlayDeck[] = [
  { id: 's-animals', title: 'Animals', emoji: '🦁', lang: 'en-GB', cards: [
    ['Lion', '🦁'], ['Elephant', '🐘'], ['Giraffe', '🦒'], ['Zebra', '🦓'], ['Cow', '🐄'], ['Goat', '🐐'], ['Dog', '🐶'], ['Cat', '🐱'], ['Chicken', '🐔'], ['Fish', '🐟'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
  { id: 's-numbers', title: 'Numbers 1–10', emoji: '🔢', lang: 'en-GB', cards: [
    ['One', '1️⃣'], ['Two', '2️⃣'], ['Three', '3️⃣'], ['Four', '4️⃣'], ['Five', '5️⃣'], ['Six', '6️⃣'], ['Seven', '7️⃣'], ['Eight', '8️⃣'], ['Nine', '9️⃣'], ['Ten', '🔟'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
  { id: 's-colours', title: 'Colours', emoji: '🎨', lang: 'en-GB', cards: [
    ['Red', '🔴'], ['Blue', '🔵'], ['Green', '🟢'], ['Yellow', '🟡'], ['Orange', '🟠'], ['Purple', '🟣'], ['Black', '⚫'], ['White', '⚪'], ['Brown', '🟤'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
  { id: 's-fruit', title: 'Fruit & food', emoji: '🍎', lang: 'en-GB', cards: [
    ['Apple', '🍎'], ['Banana', '🍌'], ['Orange', '🍊'], ['Mango', '🥭'], ['Watermelon', '🍉'], ['Bread', '🍞'], ['Egg', '🥚'], ['Milk', '🥛'], ['Maize', '🌽'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
  { id: 's-shapes', title: 'Shapes', emoji: '🔺', lang: 'en-GB', cards: [
    ['Circle', '⚪'], ['Square', '🟥'], ['Triangle', '🔺'], ['Star', '⭐'], ['Heart', '❤️'], ['Diamond', '🔷'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
  { id: 's-shona', title: 'Mhoro! (Shona)', emoji: '👋', lang: 'en-GB', cards: [
    ['Mhoro — Hello', '👋'], ['Mangwanani — Good morning', '🌅'], ['Masikati — Good afternoon', '☀️'], ['Manheru — Good evening', '🌙'],
    ['Ndatenda — Thank you', '🙏'], ['Imbwa — Dog', '🐶'], ['Katsi — Cat', '🐱'], ['Mvura — Water', '💧'],
  ].map(([w, p]) => ({ word: w, picture: p, image: null })) },
];

type View = 'home' | 'decks' | 'study' | 'look' | 'match' | 'listen' | 'stars';
interface Tile { card: PlayCard; key: number; side: 'word' | 'picture'; open: boolean; done: boolean; }

/** Kids zone: big, colourful and spoken — picture cards, two games and stars, for ECD and early primary learners. */
@Component({
  selector: 'app-kids-page',
  imports: [RouterLink, FlashcardStudyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="kids">
      <header class="hero">
        @if (view() !== 'home') { <button class="back" type="button" (click)="go('home')" aria-label="Back">⬅️</button> }
        <div class="hi"><span class="wave">👋</span> <h1>Hi {{ firstName() }}!</h1></div>
        <button class="starpill" type="button" (click)="go('stars')">⭐ {{ stars()?.total ?? 0 }} <span>{{ stars()?.level }}</span></button>
      </header>

      @switch (view()) {
        @case ('home') {
          <div class="tiles">
            <button class="tile t1" type="button" (click)="pickFor('look')"><span>🃏</span><strong>Picture cards</strong></button>
            <button class="tile t2" type="button" (click)="pickFor('match')"><span>🧩</span><strong>Match the pairs</strong></button>
            <button class="tile t3" type="button" (click)="pickFor('listen')"><span>👂</span><strong>Listen &amp; pick</strong></button>
            <button class="tile t4" type="button" (click)="go('stars')"><span>🏆</span><strong>My stars</strong></button>
            <a class="tile t5" routerLink="/my-learning"><span>📚</span><strong>My lessons</strong></a>
          </div>
          @if (courses().length) {
            <h2 class="sub">My lessons</h2>
            <div class="mini">
              @for (c of courses(); track c.id) {
                <a class="minicard" [routerLink]="['/learn', c.id]">
                  @if (c.thumbnailUrl) { <img [src]="c.thumbnailUrl" alt="" /> } @else { <span class="ph">📘</span> }
                  <strong>{{ c.title }}</strong>
                  <div class="bar"><span [style.width.%]="c.progress"></span></div>
                </a>
              }
            </div>
          }
        }
        @case ('decks') {
          <h2 class="sub">Choose cards</h2>
          <div class="tiles">
            @for (d of playDecks(); track d.id) {
              <button class="tile deckt" type="button" (click)="start(d)">
                @if (d.server?.coverUrl) { <img [src]="d.server!.coverUrl" alt="" /> } @else { <span>{{ d.emoji }}</span> }
                <strong>{{ d.title }}</strong>
              </button>
            }
          </div>
        }
        @case ('study') {
          @if (serverDeck(); as d) { <app-flashcard-study [deck]="d" [kid]="true" (closed)="go('home')" (earned)="refreshStars()" /> }
        }
        @case ('look') {
          @if (deck(); as d) {
            @let c = d.cards[lookIndex()];
            <div class="look">
              <button class="bigcard" type="button" (click)="say(c.word, d.lang)">
                @if (c.image) { <img [src]="c.image" alt="" /> } @else { <span class="pic">{{ c.picture }}</span> }
                <strong>{{ c.word }}</strong>
                <span class="tap">🔊 tap to hear</span>
              </button>
              <div class="nav">
                <button type="button" (click)="lookMove(-1)" [disabled]="lookIndex() === 0">⬅️</button>
                <span>{{ lookIndex() + 1 }} / {{ d.cards.length }}</span>
                <button type="button" (click)="lookMove(1)">{{ lookIndex() === d.cards.length - 1 ? '🎉' : '➡️' }}</button>
              </div>
            </div>
          }
        }
        @case ('match') {
          <div class="gamebar"><span>Moves: {{ moves() }}</span><span>Pairs: {{ pairsFound() }} / {{ tiles().length / 2 }}</span></div>
          <div class="board" [style.grid-template-columns]="'repeat(' + cols() + ', 1fr)'">
            @for (t of tiles(); track t.key) {
              <button type="button" class="mt" [class.open]="t.open || t.done" [class.done]="t.done" (click)="flipTile(t)" [disabled]="t.done">
                @if (t.open || t.done) {
                  @if (t.side === 'picture') { @if (t.card.image) { <img [src]="t.card.image" alt="" /> } @else { <span class="pic">{{ t.card.picture }}</span> } }
                  @else { <span class="word">{{ t.card.word }}</span> }
                } @else { <span class="q">❓</span> }
              </button>
            }
          </div>
          @if (won()) { <div class="win">🎉 You matched them all in {{ moves() }} moves! <strong>+{{ lastStars() }} ⭐</strong>
            <button class="again" type="button" (click)="start(deck()!)">Play again</button></div> }
        }
        @case ('listen') {
          @if (round(); as r) {
            <div class="gamebar"><span>Round {{ roundNo() }} / {{ totalRounds }}</span><span>Correct: {{ correct() }}</span></div>
            <button class="hear" type="button" (click)="say(r.answer.word, deck()!.lang)">🔊 Listen</button>
            <div class="options">
              @for (o of r.options; track $index) {
                <button type="button" class="opt" [class.right]="picked() !== null && o === r.answer" [class.wrong]="picked() === o && o !== r.answer" (click)="pick(o)" [disabled]="picked() !== null">
                  @if (o.image) { <img [src]="o.image" alt="" /> } @else if (o.picture) { <span class="pic">{{ o.picture }}</span> } @else { <span class="word">{{ o.word }}</span> }
                </button>
              }
            </div>
          } @else if (deck()) {
            <div class="win">🌟 You got {{ correct() }} out of {{ totalRounds }}! <strong>+{{ lastStars() }} ⭐</strong>
              <button class="again" type="button" (click)="start(deck()!)">Play again</button></div>
          }
        }
        @case ('stars') {
          @if (stars(); as s) {
            <div class="starbig"><span>⭐</span><strong>{{ s.total }}</strong><p>{{ s.level }}</p>
              @if (s.nextAt) { <div class="bar big"><span [style.width.%]="(s.total / s.nextAt) * 100"></span></div><small>{{ s.nextAt - s.total }} more stars to the next level</small> }
              <small>Today: {{ s.today }} ⭐</small></div>
            <div class="badges">
              @for (b of s.badges; track b.name) { <div class="badge" [class.got]="b.earned"><span>{{ b.name.split(' ').pop() }}</span><strong>{{ b.name.split(' ').slice(0, -1).join(' ') }}</strong><small>{{ b.stars }} ⭐</small></div> }
            </div>
          }
        }
      }
    </div>
  `,
  styles: [`
    .kids { max-width: 1000px; margin: 0 auto; padding: 18px; font-family: "Comic Sans MS", "Chalkboard SE", "Segoe UI Rounded", var(--font); }
    .hero { display: flex; align-items: center; gap: 12px; margin-bottom: 18px; }
    .hi { flex: 1; display: flex; align-items: center; gap: 10px; } .hi h1 { margin: 0; font-size: 2rem; }
    .wave { font-size: 2rem; display: inline-block; animation: wave 2s infinite; transform-origin: 70% 70%; }
    @keyframes wave { 0%, 60%, 100% { transform: rotate(0); } 10%, 30% { transform: rotate(14deg); } 20% { transform: rotate(-8deg); } }
    .back, .starpill { border: 0; border-radius: 999px; padding: 10px 16px; font: inherit; font-size: 1.2rem; cursor: pointer; background: #fde68a; color: #422006; font-weight: 700; }
    .starpill span { font-size: .8rem; margin-left: 6px; }
    .tiles { display: grid; grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); gap: 16px; }
    .tile { border: 0; border-radius: 26px; padding: 22px 12px; display: flex; flex-direction: column; align-items: center; gap: 10px; cursor: pointer; font: inherit;
      color: #fff; text-decoration: none; box-shadow: 0 6px 0 rgba(0,0,0,.15); transition: transform .12s; min-height: 160px; justify-content: center; }
    .tile:hover { transform: translateY(-3px) rotate(-1deg); } .tile:active { transform: translateY(3px); box-shadow: 0 2px 0 rgba(0,0,0,.15); }
    .tile span { font-size: 3.4rem; line-height: 1; } .tile strong { font-size: 1.15rem; text-align: center; }
    .tile img { width: 90px; height: 70px; object-fit: cover; border-radius: 14px; }
    .t1 { background: #f97316; } .t2 { background: #8b5cf6; } .t3 { background: #0ea5e9; } .t4 { background: #eab308; color: #422006; } .t5 { background: #10b981; }
    .deckt { background: linear-gradient(135deg, #ec4899, #f97316); }
    .sub { margin: 26px 0 12px; font-size: 1.4rem; }
    .mini { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 12px; }
    .minicard { display: flex; flex-direction: column; gap: 8px; padding: 12px; border-radius: 20px; background: var(--surface); border: 3px solid var(--border); color: inherit; text-decoration: none; }
    .minicard img { width: 100%; height: 100px; object-fit: cover; border-radius: 14px; } .ph { font-size: 3rem; text-align: center; }
    .bar { height: 10px; border-radius: 999px; background: var(--surface-3); overflow: hidden; } .bar span { display: block; height: 100%; background: #10b981; }
    .bar.big { height: 16px; width: 260px; }
    .look { display: flex; flex-direction: column; align-items: center; gap: 16px; }
    .bigcard { width: min(440px, 100%); min-height: 360px; border-radius: 30px; border: 6px solid #fde68a; background: #fff; color: #1f2937; display: flex; flex-direction: column;
      align-items: center; justify-content: center; gap: 12px; cursor: pointer; font: inherit; box-shadow: 0 10px 0 rgba(0,0,0,.08); }
    .bigcard img { max-width: 80%; max-height: 200px; border-radius: 18px; }
    .bigcard strong { font-size: 2.4rem; } .tap { font-size: .95rem; color: #6b7280; }
    .pic { font-size: 5rem; line-height: 1; }
    .nav { display: flex; align-items: center; gap: 20px; font-size: 1.3rem; font-weight: 700; }
    .nav button { font-size: 2.2rem; border: 0; background: #e0f2fe; border-radius: 20px; padding: 8px 22px; cursor: pointer; }
    .nav button:disabled { opacity: .4; }
    .gamebar { display: flex; justify-content: space-between; font-size: 1.2rem; font-weight: 700; margin-bottom: 12px; }
    .board { display: grid; gap: 12px; }
    .mt { aspect-ratio: 1; border-radius: 20px; border: 0; background: #8b5cf6; cursor: pointer; display: grid; place-items: center; font: inherit; color: #1f2937;
      box-shadow: 0 5px 0 rgba(0,0,0,.15); transition: transform .2s, background .2s; padding: 6px; }
    .mt.open { background: #fff; transform: rotateY(360deg); border: 4px solid #c4b5fd; }
    .mt.done { background: #dcfce7; border-color: #86efac; }
    .mt .q { font-size: 2.4rem; } .mt .pic { font-size: 3rem; } .mt img { max-width: 100%; max-height: 100%; border-radius: 12px; }
    .mt .word { font-size: 1.1rem; font-weight: 700; word-break: break-word; text-align: center; }
    .win { margin-top: 18px; padding: 18px; border-radius: 22px; background: #dcfce7; font-size: 1.4rem; text-align: center; display: flex; flex-direction: column; gap: 10px; align-items: center; }
    .again { border: 0; border-radius: 999px; padding: 12px 26px; font: inherit; font-size: 1.1rem; background: #10b981; color: #fff; cursor: pointer; font-weight: 700; }
    .hear { display: block; margin: 0 auto 18px; border: 0; border-radius: 999px; padding: 18px 40px; font: inherit; font-size: 1.8rem; background: #0ea5e9; color: #fff; cursor: pointer;
      box-shadow: 0 6px 0 rgba(0,0,0,.15); }
    .options { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; }
    .opt { aspect-ratio: 1; border-radius: 24px; border: 5px solid #e5e7eb; background: #fff; cursor: pointer; display: grid; place-items: center; font: inherit; color: #1f2937; padding: 8px; }
    .opt .pic { font-size: 4.4rem; } .opt img { max-width: 100%; max-height: 100%; border-radius: 14px; } .opt .word { font-size: 1.3rem; font-weight: 700; }
    .opt.right { border-color: #22c55e; background: #dcfce7; animation: pop .4s; } .opt.wrong { border-color: #ef4444; background: #fee2e2; animation: shake .4s; }
    @keyframes pop { 50% { transform: scale(1.08); } } @keyframes shake { 25% { transform: translateX(-8px); } 75% { transform: translateX(8px); } }
    .starbig { text-align: center; display: flex; flex-direction: column; align-items: center; gap: 6px; }
    .starbig > span { font-size: 5rem; animation: pop 1.5s infinite; } .starbig strong { font-size: 3rem; } .starbig p { font-size: 1.4rem; margin: 0; }
    .badges { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: 12px; margin-top: 22px; }
    .badge { display: flex; flex-direction: column; align-items: center; gap: 4px; padding: 14px; border-radius: 20px; background: var(--surface-2); opacity: .45; filter: grayscale(1); }
    .badge.got { opacity: 1; filter: none; background: #fef9c3; } .badge span { font-size: 2.6rem; }
    @media (max-width: 560px) { .options { grid-template-columns: repeat(2, 1fr); } .hi h1 { font-size: 1.5rem; } }
  `],
})
export class KidsPage {
  private api = inject(FlashcardsApi);
  private enrollments = inject(LearningApi);
  private auth = inject(AuthService);
  protected readonly totalRounds = 8;
  protected readonly view = signal<View>('home');
  protected readonly stars = signal<Stars | null>(null);
  protected readonly serverDecks = signal<Deck[]>([]);
  protected readonly courses = signal<{ id: number; title: string; thumbnailUrl: string | null; progress: number }[]>([]);
  protected readonly deck = signal<PlayDeck | null>(null);
  protected readonly serverDeck = signal<Deck | null>(null);
  protected readonly lookIndex = signal(0);
  protected readonly tiles = signal<Tile[]>([]);
  protected readonly moves = signal(0);
  protected readonly round = signal<{ answer: PlayCard; options: PlayCard[] } | null>(null);
  protected readonly roundNo = signal(0);
  protected readonly correct = signal(0);
  protected readonly picked = signal<PlayCard | null>(null);
  protected readonly lastStars = signal(0);
  protected readonly firstName = computed(() => this.auth.user()?.fullName.split(' ')[0] ?? 'there');
  protected readonly pairsFound = computed(() => this.tiles().filter(t => t.done).length / 2);
  protected readonly won = computed(() => this.tiles().length > 0 && this.tiles().every(t => t.done));
  protected readonly cols = computed(() => this.tiles().length > 12 ? 4 : this.tiles().length > 8 ? 4 : 3);
  protected readonly playDecks = computed<PlayDeck[]>(() => {
    const kidFirst = [...this.serverDecks()].sort((a, b) => Number(b.kidFriendly) - Number(a.kidFriendly));
    const mine = kidFirst.filter(d => d.cards > 0 && (this.purpose === 'look' || d.kidFriendly || d.cards >= 3))
      .map(d => ({ id: 'd' + d.id, title: d.title, emoji: '🃏', lang: d.language, cards: [], server: d }));
    return [...mine, ...STARTER];
  });
  private purpose: View = 'look';
  private open: Tile[] = [];
  private lock = false;
  private order: PlayCard[] = [];

  constructor() {
    this.refreshStars();
    this.api.decks().subscribe(d => this.serverDecks.set(d));
    this.enrollments.myLearning().subscribe({
      next: list => this.courses.set(list.slice(0, 6).map(e => ({ id: e.course.id, title: e.course.title, thumbnailUrl: e.course.thumbnailUrl, progress: e.progress?.percent ?? 0 }))),
      error: () => {},
    });
  }

  protected refreshStars() { this.api.stars().subscribe(s => this.stars.set(s)); }
  protected go(v: View) { speechSynthesis?.cancel(); this.view.set(v); }
  protected pickFor(purpose: View) { this.purpose = purpose; this.go('decks'); }
  protected say(text: string, lang = 'en-GB') { speak(text, lang, 0.8); }

  protected start(d: PlayDeck) {
    if (d.server && !d.cards.length) {
      if (this.purpose === 'look' && d.server) { this.serverDeck.set(d.server); this.deck.set(d); this.go('study'); return; }
      this.api.deck(d.server.id).subscribe(detail => {
        // the picture side shows the card's image, or its back text when it has none
        const cards = detail.cards.map(c => ({ word: c.front, image: c.imageUrl, picture: c.imageUrl ? null : c.back }));
        this.begin({ ...d, cards });
      });
      return;
    }
    this.begin(d);
  }

  private begin(d: PlayDeck) {
    this.deck.set(d);
    if (this.purpose === 'look') { this.lookIndex.set(0); this.go('look'); setTimeout(() => this.say(d.cards[0]?.word ?? '', d.lang), 300); return; }
    if (this.purpose === 'match') this.setupMatch(d);
    if (this.purpose === 'listen') this.setupListen(d);
    this.go(this.purpose);
  }

  protected lookMove(step: number) {
    const d = this.deck();
    if (!d) return;
    const n = this.lookIndex() + step;
    if (n >= d.cards.length) { this.reward(2, 'look'); this.go('home'); return; }
    this.lookIndex.set(Math.max(0, n));
    this.say(d.cards[this.lookIndex()].word, d.lang);
  }

  // ---------------- match the pairs
  private setupMatch(d: PlayDeck) {
    const pick = this.shuffle(d.cards).slice(0, 6);
    let key = 0;
    const tiles: Tile[] = [];
    for (const c of pick) {
      tiles.push({ card: c, key: key++, side: 'word', open: false, done: false });
      tiles.push({ card: c, key: key++, side: 'picture', open: false, done: false });
    }
    this.tiles.set(this.shuffle(tiles));
    this.moves.set(0);
    this.open = [];
    this.lock = false;
  }

  protected flipTile(t: Tile) {
    if (this.lock || t.open || t.done) return;
    t.open = true;
    this.open.push(t);
    if (t.side === 'word') this.say(t.card.word, this.deck()?.lang);
    this.tiles.set([...this.tiles()]);
    if (this.open.length < 2) return;
    this.moves.update(m => m + 1);
    const [a, b] = this.open;
    this.open = [];
    if (a.card === b.card && a.side !== b.side) {
      a.done = b.done = true;
      this.tiles.set([...this.tiles()]);
      if (this.won()) { const s = this.moves() <= 8 ? 5 : this.moves() <= 12 ? 4 : 3; this.reward(s, 'match-pairs'); this.say('Well done!'); }
    } else {
      this.lock = true;
      setTimeout(() => { a.open = b.open = false; this.lock = false; this.tiles.set([...this.tiles()]); }, 900);
    }
  }

  // ---------------- listen and pick
  private setupListen(d: PlayDeck) {
    this.order = this.shuffle(d.cards).slice(0, Math.min(this.totalRounds, d.cards.length));
    while (this.order.length < this.totalRounds && d.cards.length) this.order.push(d.cards[Math.floor(Math.random() * d.cards.length)]);
    this.roundNo.set(0);
    this.correct.set(0);
    this.nextRound(d);
  }

  private nextRound(d: PlayDeck) {
    const i = this.roundNo();
    if (i >= this.totalRounds) {
      this.round.set(null);
      this.reward(Math.max(1, Math.min(5, Math.round(this.correct() / 1.6))), 'listen-pick');
      return;
    }
    const answer = this.order[i];
    const others = this.shuffle(d.cards.filter(c => c !== answer && c.word !== answer.word)).slice(0, 2);
    this.round.set({ answer, options: this.shuffle([answer, ...others]) });
    this.roundNo.set(i + 1);
    this.picked.set(null);
    setTimeout(() => this.say(answer.word, d.lang), 350);
  }

  protected pick(o: PlayCard) {
    const r = this.round(), d = this.deck();
    if (!r || !d || this.picked()) return;
    this.picked.set(o);
    const right = o === r.answer;
    if (right) this.correct.update(c => c + 1);
    this.say(right ? 'Yes! ' + r.answer.word : 'Oops! It was ' + r.answer.word, d.lang);
    setTimeout(() => this.nextRound(d), 1500);
  }

  private reward(stars: number, game: string) {
    this.lastStars.set(stars);
    this.api.addStars(stars, game).subscribe({ next: s => this.stars.set(s), error: () => {} });
  }

  private shuffle<T>(a: T[]) { const b = [...a]; for (let i = b.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [b[i], b[j]] = [b[j], b[i]]; } return b; }
}
