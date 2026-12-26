import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { Page } from '../core/models';

export const CLASS_LEVELS: { id: string; label: string; group: string }[] = [
  { id: 'ECD_A', label: 'ECD A', group: 'Early childhood' }, { id: 'ECD_B', label: 'ECD B', group: 'Early childhood' },
  ...[1, 2, 3, 4, 5, 6, 7].map(n => ({ id: 'GRADE_' + n, label: 'Grade ' + n, group: 'Primary' })),
  { id: 'FORM_1', label: 'Form 1', group: 'Secondary' }, { id: 'FORM_2', label: 'Form 2', group: 'Secondary' }, { id: 'FORM_3', label: 'Form 3', group: 'Secondary' },
  { id: 'FORM_4', label: 'Form 4', group: 'Secondary' }, { id: 'FORM_5', label: 'Form 5 (Lower Six)', group: 'Secondary' }, { id: 'FORM_6', label: 'Form 6 (Upper Six)', group: 'Secondary' },
  { id: 'TERTIARY', label: 'College / university', group: 'Beyond school' }, { id: 'PROFESSIONAL', label: 'Professional', group: 'Beyond school' },
];
export const CLASS_GROUPS = ['Early childhood', 'Primary', 'Secondary', 'Beyond school'];
export const classLabel = (id: string | null | undefined) => CLASS_LEVELS.find(c => c.id === id)?.label ?? '';

export interface Step { stage: string; minutes: number | null; teacher: string; learners: string; }
export interface LessonPlan {
  id?: number; teacherId?: number; teacherName?: string; courseId: number | null; courseTitle?: string | null; schemeId: number | null; schemeWeek: number | null;
  schoolName: string | null; subject: string; classLevel: string | null; classLabel?: string; className: string | null; lessonDate: string | null; startTime: string | null;
  durationMinutes: number | null; learnersCount: number | null; topic: string; subTopic: string | null; objectives: string | null; competences: string | null;
  values: string | null; assumedKnowledge: string | null; media: string | null; references: string | null; methods: string | null; steps: Step[];
  assessment: string | null; homework: string | null; evaluation: string | null; status: string; supervisorComment?: string | null; checkedBy?: string | null;
  checkedAt?: string | null; updatedAt?: string;
}
export interface Week { weekNo: number | null; weekEnding: string | null; topic: string; objectives: string | null; competences: string | null; content: string | null;
  methods: string | null; media: string | null; references: string | null; evaluation: string | null; }
export interface Scheme {
  id?: number; teacherId?: number; teacherName?: string; courseId: number | null; courseTitle?: string | null; schoolName: string | null; subject: string;
  classLevel: string | null; classLabel?: string; className: string | null; term: number; year: number; aims: string | null; weeks: Week[]; plans?: number; updatedAt?: string;
}

@Injectable({ providedIn: 'root' })
export class PlanningApi {
  private api = inject(ApiService);
  plans(q = '', page = 0) { return this.api.get<Page<LessonPlan>>('/lesson-plans', { q, page, size: 50 }); }
  review(status = '', q = '', page = 0) { return this.api.get<Page<LessonPlan>>('/lesson-plans/review', { status, q, page, size: 50 }); }
  plan(id: number) { return this.api.get<LessonPlan>(`/lesson-plans/${id}`); }
  createPlan(p: LessonPlan) { return this.api.post<LessonPlan>('/lesson-plans', p); }
  updatePlan(id: number, p: LessonPlan) { return this.api.put<LessonPlan>(`/lesson-plans/${id}`, p); }
  duplicate(id: number) { return this.api.post<LessonPlan>(`/lesson-plans/${id}/duplicate`); }
  deletePlan(id: number) { return this.api.delete(`/lesson-plans/${id}`); }
  check(id: number, comment: string) { return this.api.post<LessonPlan>(`/lesson-plans/${id}/review`, { comment }); }
  planPdf(id: number, name: string) { this.api.download(`/lesson-plans/${id}/pdf`, name); }
  schemes(all = false) { return this.api.get<Scheme[]>('/schemes', { all }); }
  scheme(id: number) { return this.api.get<Scheme>(`/schemes/${id}`); }
  createScheme(s: Scheme) { return this.api.post<Scheme>('/schemes', s); }
  updateScheme(id: number, s: Scheme) { return this.api.put<Scheme>(`/schemes/${id}`, s); }
  deleteScheme(id: number) { return this.api.delete(`/schemes/${id}`); }
  schemePdf(id: number, name: string) { this.api.download(`/schemes/${id}/pdf`, name); }
}
