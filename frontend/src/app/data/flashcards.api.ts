import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export type Rating = 'AGAIN' | 'HARD' | 'GOOD' | 'EASY';
export interface Deck {
  id: number; title: string; description: string | null; courseId: number | null; courseTitle: string | null; ownerId: number; ownerName: string;
  educationLevel: string | null; language: string; kidFriendly: boolean; published: boolean; cards: number; due: number; fresh: number;
  mastered: number; canEdit: boolean; coverUrl: string | null;
}
export interface Flashcard { id: number; front: string; back: string; imageUrl: string | null; sortOrder: number; box: number | null; }
export interface DeckDetail { deck: Deck; cards: Flashcard[]; }
export interface DeckRequest { title: string; description: string | null; courseId: number | null; educationLevel: string | null; language: string; kidFriendly: boolean; published: boolean; }
export interface ReviewResult { cardId: number; box: number; dueAt: string; starsEarned: number; }
export interface Stars { total: number; today: number; level: string; levelIndex: number; nextAt: number | null; earnedNow: number; badges: { name: string; stars: number; earned: boolean }[]; }

export const EDUCATION_LEVELS: { id: string; label: string; short: string }[] = [
  { id: 'ECD', label: 'ECD / pre-school (ages 3–5)', short: 'ECD' },
  { id: 'PRIMARY_LOWER', label: 'Infant primary (Grades 1–3)', short: 'Grades 1–3' },
  { id: 'PRIMARY_UPPER', label: 'Junior primary (Grades 4–7)', short: 'Grades 4–7' },
  { id: 'SECONDARY_O', label: 'Secondary: Forms 1–4, O Level, IGCSE', short: 'O Level' },
  { id: 'SECONDARY_A', label: 'High school: Forms 5–6, A Level, AS', short: 'A Level' },
  { id: 'TERTIARY', label: 'College & university', short: 'Tertiary' },
  { id: 'PROFESSIONAL', label: 'Workplace & professional', short: 'Professional' },
];
export const levelLabel = (id: string | null | undefined) => EDUCATION_LEVELS.find(l => l.id === id)?.short ?? '';

/** Speaks text with the browser's built-in voices (no internet needed on most devices). */
export function speak(text: string, lang = 'en-GB', rate = 0.9) {
  if (typeof speechSynthesis === 'undefined' || !text) return;
  speechSynthesis.cancel();
  const u = new SpeechSynthesisUtterance(text);
  u.lang = lang;
  u.rate = rate;
  const voice = speechSynthesis.getVoices().find(v => v.lang.toLowerCase().startsWith(lang.toLowerCase().slice(0, 2)));
  if (voice) u.voice = voice;
  speechSynthesis.speak(u);
}

@Injectable({ providedIn: 'root' })
export class FlashcardsApi {
  private api = inject(ApiService);
  decks(teaching = false) { return this.api.get<Deck[]>('/flashcards/decks', { teaching }); }
  deck(id: number) { return this.api.get<DeckDetail>(`/flashcards/decks/${id}`); }
  create(body: DeckRequest) { return this.api.post<Deck>('/flashcards/decks', body); }
  update(id: number, body: DeckRequest) { return this.api.put<Deck>(`/flashcards/decks/${id}`, body); }
  remove(id: number) { return this.api.delete(`/flashcards/decks/${id}`); }
  addCard(deckId: number, front: string, back: string) { return this.api.post<Flashcard>(`/flashcards/decks/${deckId}/cards`, { front, back }); }
  importText(deckId: number, text: string) { return this.api.post<Flashcard[]>(`/flashcards/decks/${deckId}/import`, { text }); }
  updateCard(id: number, front: string, back: string) { return this.api.put<Flashcard>(`/flashcards/cards/${id}`, { front, back }); }
  deleteCard(id: number) { return this.api.delete(`/flashcards/cards/${id}`); }
  setImage(id: number, file: File) { return this.api.upload<Flashcard>(`/flashcards/cards/${id}/image`, file); }
  removeImage(id: number) { return this.api.delete<Flashcard>(`/flashcards/cards/${id}/image`); }
  study(deckId: number, limit = 20, all = false) { return this.api.get<Flashcard[]>(`/flashcards/decks/${deckId}/study`, { limit, all }); }
  review(cardId: number, rating: Rating) { return this.api.post<ReviewResult>(`/flashcards/cards/${cardId}/review`, { rating }); }
  stars() { return this.api.get<Stars>('/kids/me'); }
  addStars(stars: number, game: string) { return this.api.post<Stars>('/kids/stars', { stars, game }); }
  learningProfile() { return this.api.get<{ educationLevel: string | null; kidsMode: boolean }>('/account/learning-profile'); }
  setLearningProfile(educationLevel: string | null) { return this.api.put<{ educationLevel: string | null; kidsMode: boolean }>('/account/learning-profile', { educationLevel }); }
}
