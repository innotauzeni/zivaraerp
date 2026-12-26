import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Course } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { Deck, DeckDetail, DeckRequest, EDUCATION_LEVELS, Flashcard, FlashcardsApi, levelLabel } from '../../data/flashcards.api';
import { UI } from '../../shared/ui';
import { FlashcardStudyComponent } from './study.component';

const LANGUAGES = [
  { id: 'en-GB', label: 'English' }, { id: 'sn-ZW', label: 'ChiShona' }, { id: 'nd-ZW', label: 'isiNdebele' }, { id: 'fr-FR', label: 'French' },
  { id: 'pt-PT', label: 'Portuguese' }, { id: 'sw-KE', label: 'Kiswahili' }, { id: 'zu-ZA', label: 'isiZulu' }, { id: 'es-ES', label: 'Spanish' },
];
const emptyDeck = (): DeckRequest => ({ title: '', description: null, courseId: null, educationLevel: null, language: 'en-GB', kidFriendly: false, published: true });

/** Flashcards: study decks from your courses and your own, make decks, add cards (with pictures), paste from Excel. */
@Component({
  selector: 'app-flashcards-page',
  imports: [FormsModule, FlashcardStudyComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      @if (studying(); as d) {
        <app-page-header [eyebrow]="d.courseTitle || 'My deck'" [title]="d.title">
          <button class="btn btn-ghost" type="button" (click)="close()"><app-icon name="chevron-left" [size]="16" /> All decks</button>
        </app-page-header>
        <div style="margin-top:18px"><app-flashcard-study [deck]="d" [kid]="d.kidFriendly" (closed)="close()" /></div>
      } @else if (editing(); as e) {
        <app-page-header [eyebrow]="e.deck.courseTitle || 'My deck'" [title]="e.deck.title" [subtitle]="e.cards.length + ' cards'">
          <button class="btn btn-ghost" type="button" (click)="close()"><app-icon name="chevron-left" [size]="16" /> All decks</button>
          <button class="btn btn-outline" type="button" (click)="openDeckForm(e.deck)"><app-icon name="pencil" [size]="15" /> Deck settings</button>
          <button class="btn btn-primary" type="button" (click)="study(e.deck)" [disabled]="!e.cards.length"><app-icon name="play" [size]="15" /> Study</button>
        </app-page-header>
        <div class="editor">
          <div class="card add">
            <strong>Add a card</strong>
            <div class="grid-2">
              <div class="field"><label for="ff">Front (question, word, picture name)</label><textarea id="ff" class="textarea" rows="2" [(ngModel)]="front" maxlength="1000"></textarea></div>
              <div class="field"><label for="fb">Back (answer)</label><textarea id="fb" class="textarea" rows="2" [(ngModel)]="back" maxlength="2000" (keydown.control.enter)="addCard(e)"></textarea></div>
            </div>
            <div class="row" style="gap:8px">
              <button class="btn btn-primary btn-sm" type="button" (click)="addCard(e)" [disabled]="!front.trim() || !back.trim()"><app-icon name="plus" [size]="14" /> Add card</button>
              <button class="btn btn-ghost btn-sm" type="button" (click)="importOpen.set(true)"><app-icon name="clipboard-list" [size]="14" /> Paste many from Excel</button>
              <span class="faint small">Tip: Ctrl+Enter adds the card.</span>
            </div>
          </div>
          @if (!e.cards.length) { <app-empty icon="layers" title="No cards yet" text="Add your first card above, or paste a list from Excel or Word." /> }
          <div class="cards">
            @for (c of e.cards; track c.id) {
              <div class="card fc">
                <div class="img">
                  @if (c.imageUrl) { <img [src]="c.imageUrl" alt="" /> <button class="link small" type="button" (click)="removeImage(e, c)">Remove picture</button> }
                  @else { <label class="pick"><app-icon name="image-plus" [size]="18" /><span>Picture</span><input type="file" accept="image/*" hidden (change)="setImage(e, c, $event)" /></label> }
                </div>
                @if (editCard() === c.id) {
                  <div class="fields">
                    <textarea class="textarea" rows="2" [(ngModel)]="editFront" maxlength="1000"></textarea>
                    <textarea class="textarea" rows="2" [(ngModel)]="editBack" maxlength="2000"></textarea>
                    <div class="row" style="gap:6px"><button class="btn btn-primary btn-sm" type="button" (click)="saveCard(e, c)">Save</button>
                      <button class="btn btn-ghost btn-sm" type="button" (click)="editCard.set(null)">Cancel</button></div>
                  </div>
                } @else {
                  <div class="fields" (dblclick)="startEdit(c)">
                    <strong>{{ c.front }}</strong>
                    <span class="muted">{{ c.back }}</span>
                  </div>
                  <div class="acts">
                    <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="startEdit(c)" aria-label="Edit"><app-icon name="pencil" [size]="14" /></button>
                    <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="deleteCard(e, c)" aria-label="Delete"><app-icon name="trash-2" [size]="14" /></button>
                  </div>
                }
              </div>
            }
          </div>
        </div>
      } @else {
        <app-page-header [eyebrow]="teaching ? 'Teaching' : 'Learning'" title="Flashcards"
          [subtitle]="teaching ? 'Make flashcard decks for your courses. Learners study them with spaced repetition.' : 'Study a little every day: cards you know come back less often, cards you miss come back soon.'">
          <button class="btn btn-primary" type="button" (click)="openDeckForm(null)"><app-icon name="plus" [size]="16" /> New deck</button>
        </app-page-header>
        @if (decks(); as list) {
          @if (!list.length) {
            <app-empty icon="layers" title="No decks yet" [text]="teaching ? 'Create a deck for one of your courses.' : 'Decks from your courses appear here. You can also make your own.'" />
          } @else {
            @if (dueTotal()) { <div class="card due"><app-icon name="clock" [size]="18" /> <strong>{{ dueTotal() }}</strong> card{{ dueTotal() === 1 ? ' is' : 's are' }} ready to review today.</div> }
            <div class="decks">
              @for (d of list; track d.id) {
                <article class="card deck">
                  <div class="cover" [style.background-image]="d.coverUrl ? 'url(' + d.coverUrl + ')' : null">
                    @if (!d.coverUrl) { <app-icon name="layers" [size]="28" /> }
                    @if (d.kidFriendly) { <span class="kidtag">For young learners</span> }
                  </div>
                  <div class="info">
                    <h3>{{ d.title }}</h3>
                    <span class="small muted">{{ d.courseTitle || 'My own deck' }}{{ d.educationLevel ? ' · ' + level(d.educationLevel) : '' }}{{ !d.published ? ' · hidden' : '' }}</span>
                  </div>
                  <div class="nums">
                    <div><strong>{{ d.cards }}</strong><span>cards</span></div>
                    <div><strong>{{ d.due }}</strong><span>due</span></div>
                    <div><strong>{{ d.fresh }}</strong><span>new</span></div>
                    <div><strong>{{ d.mastered }}</strong><span>known</span></div>
                  </div>
                  <div class="actions">
                    <button class="btn btn-primary btn-sm" type="button" (click)="study(d)" [disabled]="!d.cards"><app-icon name="play" [size]="14" /> Study</button>
                    @if (d.canEdit) {
                      <button class="btn btn-outline btn-sm" type="button" (click)="edit(d.id)"><app-icon name="pencil" [size]="14" /> Cards</button>
                      <button class="btn btn-ghost btn-sm icon-only" type="button" (click)="deleteDeck(d)" aria-label="Delete deck"><app-icon name="trash-2" [size]="14" /></button>
                    }
                  </div>
                </article>
              }
            </div>
          }
        } @else { <div class="skeleton" style="height:240px"></div> }
      }
    </div>

    <app-modal [title]="deckEditing() ? 'Deck settings' : 'New deck'" [open]="deckForm()" (closed)="deckForm.set(false)" [width]="560">
      @if (deckForm()) {
        <div class="stack">
          <div class="field"><label for="dt">Title</label><input id="dt" class="input" [(ngModel)]="df.title" maxlength="150" placeholder="e.g. Chemical symbols, Shona animals, Times tables" /></div>
          <div class="field"><label for="dd">Description <span class="faint">(optional)</span></label><input id="dd" class="input" [(ngModel)]="df.description" maxlength="1000" /></div>
          @if (!deckEditing() && courses().length) {
            <div class="field"><label for="dc">For a course</label>
              <select id="dc" class="select" [(ngModel)]="df.courseId">
                <option [ngValue]="null">{{ teaching ? '— choose a course —' : 'No — my own deck' }}</option>
                @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
              </select>
              <span class="faint small">Course decks are shared with everyone enrolled in the course.</span></div>
          }
          <div class="grid-2">
            <div class="field"><label for="dl">Level</label>
              <select id="dl" class="select" [(ngModel)]="df.educationLevel"><option [ngValue]="null">Any</option>
                @for (l of levels; track l.id) { <option [ngValue]="l.id">{{ l.label }}</option> }</select></div>
            <div class="field"><label for="dg">Language (for read-aloud)</label>
              <select id="dg" class="select" [(ngModel)]="df.language">@for (l of languages; track l.id) { <option [ngValue]="l.id">{{ l.label }}</option> }</select></div>
          </div>
          <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="df.kidFriendly" /> For young learners (big pictures, read aloud, games in the Kids zone)</label>
          @if (df.courseId) { <label class="row" style="gap:8px"><input type="checkbox" [(ngModel)]="df.published" /> Visible to learners</label> }
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="deckForm.set(false)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="saveDeck()" [disabled]="!df.title.trim() || (teaching && !deckEditing() && !df.courseId)">Save</button></div>
        </div>
      }
    </app-modal>

    <app-modal title="Paste cards" [open]="importOpen()" (closed)="importOpen.set(false)" [width]="600">
      @if (importOpen()) {
        <div class="stack">
          <p class="muted small">One card per line. Put the front and back in two Excel columns and copy them, or separate them with <code>;</code> or <code> = </code>.</p>
          <textarea class="textarea mono" rows="10" [(ngModel)]="importText" placeholder="Na	Sodium&#10;K; Potassium&#10;Fe = Iron"></textarea>
          <div class="row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="importOpen.set(false)">Cancel</button>
            <button class="btn btn-primary" type="button" (click)="doImport()" [disabled]="!importText.trim()">Add cards</button></div>
        </div>
      }
    </app-modal>
  `,
  styles: [`
    .due { display: flex; align-items: center; gap: 8px; margin: 18px 0 0; background: var(--primary-soft); border-color: transparent; }
    .decks { display: grid; grid-template-columns: repeat(auto-fill, minmax(270px, 1fr)); gap: 16px; margin-top: 18px; }
    .deck { display: flex; flex-direction: column; gap: 12px; padding: 0; overflow: hidden; }
    .cover { height: 110px; background: linear-gradient(135deg, var(--primary), var(--accent)); background-size: cover; background-position: center;
      display: grid; place-items: center; color: #fff; position: relative; }
    .kidtag { position: absolute; top: 8px; left: 8px; font-size: .7rem; font-weight: 700; padding: 3px 8px; border-radius: 999px; background: #fde047; color: #422006; }
    .info { padding: 0 16px; } .info h3 { margin: 0 0 2px; font-size: 1rem; }
    .nums { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; padding: 0 16px; }
    .nums div { display: flex; flex-direction: column; align-items: center; padding: 5px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .nums strong { font-size: 1rem; } .nums span { font-size: .66rem; color: var(--text-muted); }
    .actions { display: flex; gap: 6px; padding: 0 16px 16px; margin-top: auto; }
    .editor { display: flex; flex-direction: column; gap: 14px; margin-top: 18px; }
    .add { display: flex; flex-direction: column; gap: 10px; }
    .cards { display: flex; flex-direction: column; gap: 8px; }
    .fc { display: flex; gap: 14px; align-items: center; padding: 10px 14px; }
    .img { width: 84px; flex-shrink: 0; display: flex; flex-direction: column; align-items: center; gap: 4px; }
    .img img { width: 84px; height: 64px; object-fit: cover; border-radius: 8px; }
    .pick { width: 84px; height: 64px; border: 1px dashed var(--border); border-radius: 8px; display: flex; flex-direction: column; align-items: center; justify-content: center;
      gap: 2px; font-size: .7rem; color: var(--text-muted); cursor: pointer; }
    .fields { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 4px; }
    .acts { display: flex; gap: 2px; }
    .link { background: none; border: 0; color: var(--primary); cursor: pointer; padding: 0; font: inherit; }
    .mono { font-family: ui-monospace, Consolas, monospace; }
  `],
})
export class FlashcardsPage {
  private api = inject(FlashcardsApi);
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  protected readonly teaching = !!this.route.snapshot.data['teaching'];
  protected readonly levels = EDUCATION_LEVELS;
  protected readonly languages = LANGUAGES;
  protected readonly decks = signal<Deck[] | null>(null);
  protected readonly editing = signal<DeckDetail | null>(null);
  protected readonly studying = signal<Deck | null>(null);
  protected readonly courses = signal<Course[]>([]);
  protected readonly deckForm = signal(false);
  protected readonly deckEditing = signal<Deck | null>(null);
  protected readonly importOpen = signal(false);
  protected readonly editCard = signal<number | null>(null);
  protected readonly dueTotal = computed(() => (this.decks() ?? []).reduce((s, d) => s + d.due, 0));
  protected df: DeckRequest = emptyDeck();
  protected front = '';
  protected back = '';
  protected editFront = '';
  protected editBack = '';
  protected importText = '';

  constructor() {
    this.catalog.mine(0, 100).subscribe({ next: p => this.courses.set(p.content), error: () => {} });
    this.route.queryParamMap.subscribe(q => {
      const deck = Number(q.get('deck')) || null, mode = q.get('mode');
      this.editing.set(null);
      this.studying.set(null);
      if (deck && mode === 'study') this.api.deck(deck).subscribe(d => this.studying.set(d.deck));
      else if (deck) this.api.deck(deck).subscribe(d => this.editing.set(d));
      else this.load();
    });
  }

  private load() { this.api.decks(this.teaching).subscribe(d => this.decks.set(d)); }
  protected level(id: string) { return levelLabel(id); }
  protected close() { void this.router.navigate([], { queryParams: {} }); }
  protected edit(id: number) { void this.router.navigate([], { queryParams: { deck: id } }); }
  protected study(d: Deck) { void this.router.navigate([], { queryParams: { deck: d.id, mode: 'study' } }); }

  protected openDeckForm(d: Deck | null) {
    this.deckEditing.set(d);
    this.df = d ? { title: d.title, description: d.description, courseId: d.courseId, educationLevel: d.educationLevel, language: d.language,
      kidFriendly: d.kidFriendly, published: d.published } : emptyDeck();
    this.deckForm.set(true);
  }

  protected saveDeck() {
    const d = this.deckEditing();
    (d ? this.api.update(d.id, this.df) : this.api.create(this.df)).subscribe(saved => {
      this.deckForm.set(false);
      this.toast.success(d ? 'Deck saved' : 'Deck created — now add cards');
      if (d) { const e = this.editing(); if (e) this.editing.set({ ...e, deck: saved }); else this.load(); }
      else this.edit(saved.id);
    });
  }

  protected deleteDeck(d: Deck) {
    if (!confirm(`Delete "${d.title}" and its ${d.cards} cards? Everyone's progress on it is lost.`)) return;
    this.api.remove(d.id).subscribe(() => { this.toast.success('Deck deleted'); this.load(); });
  }

  protected addCard(e: DeckDetail) {
    if (!this.front.trim() || !this.back.trim()) return;
    this.api.addCard(e.deck.id, this.front.trim(), this.back.trim()).subscribe(c => {
      this.editing.set({ ...e, cards: [...e.cards, c] });
      this.front = ''; this.back = '';
    });
  }

  protected doImport() {
    const e = this.editing();
    if (!e) return;
    this.api.importText(e.deck.id, this.importText).subscribe(list => {
      this.editing.set({ ...e, cards: [...e.cards, ...list] });
      this.importOpen.set(false);
      this.importText = '';
      this.toast.success(`${list.length} cards added`);
    });
  }

  protected startEdit(c: Flashcard) { this.editFront = c.front; this.editBack = c.back; this.editCard.set(c.id); }
  protected saveCard(e: DeckDetail, c: Flashcard) {
    this.api.updateCard(c.id, this.editFront.trim(), this.editBack.trim()).subscribe(u => {
      this.editing.set({ ...e, cards: e.cards.map(x => x.id === c.id ? u : x) });
      this.editCard.set(null);
    });
  }
  protected deleteCard(e: DeckDetail, c: Flashcard) {
    this.api.deleteCard(c.id).subscribe(() => this.editing.set({ ...e, cards: e.cards.filter(x => x.id !== c.id) }));
  }
  protected setImage(e: DeckDetail, c: Flashcard, ev: Event) {
    const file = (ev.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.api.setImage(c.id, file).subscribe(u => this.editing.set({ ...e, cards: e.cards.map(x => x.id === c.id ? u : x) }));
  }
  protected removeImage(e: DeckDetail, c: Flashcard) {
    this.api.removeImage(c.id).subscribe(u => this.editing.set({ ...e, cards: e.cards.map(x => x.id === c.id ? u : x) }));
  }
}
