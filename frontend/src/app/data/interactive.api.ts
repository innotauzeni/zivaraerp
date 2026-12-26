import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export type SlideType = 'content' | 'mcq' | 'truefalse' | 'fillblank' | 'match' | 'order' | 'flashcards';

/** A slide as the teacher edits it (with answers). Learners receive a version without them. */
export interface Slide {
  id: string; type: SlideType; title?: string; imageUrl?: string; imageKey?: string; videoUrl?: string; explanation?: string;
  body?: string;                                              // content
  question?: string; options?: { text: string; correct?: boolean }[]; multiple?: boolean;   // mcq
  statement?: string; answer?: boolean;                       // truefalse
  text?: string; caseSensitive?: boolean; parts?: (string | null)[]; blankCount?: number;   // fillblank
  prompt?: string; pairs?: { left: string; right: string }[]; lefts?: string[]; rights?: string[];   // match
  items?: string[];                                           // order
  cards?: { front: string; back: string }[];                  // flashcards
}
export interface Activity { passMark: number; showAnswers: boolean; intro: string; slides: Slide[]; }
export interface Attempt { id: number; scorePercent: number; correct: number; total: number; passed: boolean; durationSeconds: number | null; createdAt: string; }
export interface ActivityView { lessonId: number; courseId: number; title: string; editable: boolean; canTrack: boolean; definition: Activity; attempts: Attempt[]; completed: boolean; }
export interface SlideResult { slideId: string; correct: boolean; explanation: string; correctAnswer: unknown; parts: boolean[] | null; }
export interface ActivityResult { scorePercent: number; correct: number; total: number; passed: boolean; passMark: number; recorded: boolean; slides: SlideResult[]; }
export interface ReportRow { userId: number; name: string; email: string; status: string; score: number | null; bestScore: number | null; attempts: number; completed: boolean;
  lastActivity: string | null; timeSeconds: number | null; }
export interface LessonReport { lessonId: number; title: string; type: string; enrolled: number; started: number; completed: number; averageScore: number | null; learners: ReportRow[]; }

export const GRADED: SlideType[] = ['mcq', 'truefalse', 'fillblank', 'match', 'order'];

@Injectable({ providedIn: 'root' })
export class InteractiveApi {
  private api = inject(ApiService);
  get(lessonId: number) { return this.api.get<ActivityView>(`/lessons/${lessonId}/interactive`); }
  save(lessonId: number, a: Activity) { return this.api.put<ActivityView>(`/lessons/${lessonId}/interactive`, a); }
  check(lessonId: number, slideId: string, answer: unknown) { return this.api.post<SlideResult>(`/lessons/${lessonId}/interactive/check`, { slideId, answer }, true); }
  submit(lessonId: number, answers: Record<string, unknown>, durationSeconds: number) {
    return this.api.post<ActivityResult>(`/lessons/${lessonId}/interactive/submit`, { answers, durationSeconds });
  }
  uploadImage(lessonId: number, file: File) {
    const fd = new FormData(); fd.append('file', file);
    return this.api.post<{ key: string; url: string }>(`/lessons/${lessonId}/interactive/media`, fd);
  }
  exportScorm(lessonId: number, title: string) { this.api.download(`/lessons/${lessonId}/interactive/scorm`, `${title.replace(/[^\w\- ]+/g, '').trim() || 'activity'} (SCORM).zip`); }
  report(lessonId: number) { return this.api.get<LessonReport>(`/lessons/${lessonId}/report`); }
}
