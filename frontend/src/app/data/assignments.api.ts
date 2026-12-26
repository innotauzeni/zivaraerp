import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API, ApiService } from '../core/api.service';

export type SubmissionStatus = 'SUBMITTED' | 'GRADED' | 'RETURNED';
export interface SubmissionView {
  id: number; assignmentId: number; assignmentTitle: string; courseId: number; courseTitle: string; userId: number; userName: string;
  userEmail: string; body: string | null; fileName: string | null; fileUrl: string | null; status: SubmissionStatus; late: boolean;
  submittedAt: string; points: number | null; maxPoints: number; feedback: string | null; gradedAt: string | null;
}
export interface AssignmentView {
  id: number; courseId: number; courseTitle: string; lessonId: number | null; lessonTitle: string | null; title: string;
  instructions: string | null; dueAt: string | null; maxPoints: number; allowLate: boolean; published: boolean; overdue: boolean;
  attachmentName: string | null; attachmentUrl: string | null; createdAt: string; submittedCount: number | null; gradedCount: number | null;
  mine: SubmissionView | null;
}
export interface AssignmentRequest { title: string; instructions: string | null; dueAt: string | null; maxPoints: number; allowLate: boolean; published: boolean; lessonId: number | null; }
export interface RosterRow { userId: number; name: string; email: string; submission: SubmissionView | null; }
export interface Roster { assignment: AssignmentView; learners: RosterRow[]; }

export interface GradeColumn { key: string; kind: 'QUIZ' | 'EXAM' | 'ASSIGNMENT'; id: number; title: string; maxPoints: number | null; dueAt: string | null; }
export interface GradeCell { percent: number | null; points: number | null; status: 'PASSED' | 'FAILED' | 'GRADED' | 'SUBMITTED' | 'LATE' | 'MISSING' | 'NONE'; }
export interface GradeRow { userId: number; name: string; email: string; progress: number; completed: boolean; average: number | null; missing: number; cells: Record<string, GradeCell>; }
export interface CourseGradebook { courseId: number; courseTitle: string; columns: GradeColumn[]; rows: GradeRow[]; classAverage: number | null; }
export interface ReportItem { kind: 'QUIZ' | 'EXAM' | 'ASSIGNMENT'; id: number; title: string; percent: number | null; points: number | null; maxPoints: number | null;
  status: GradeCell['status']; feedback: string | null; dueAt: string | null; }
export interface CourseReport { courseId: number; courseTitle: string; instructorName: string; progress: number; completed: boolean; completedAt: string | null;
  certificateCode: string | null; average: number | null; missing: number; items: ReportItem[]; }

export interface Person { id: number; name: string; email: string; avatarUrl: string | null; linkedAt: string; }
export interface Upcoming { courseId: number; courseTitle: string; assignmentId: number; title: string; dueAt: string; }
export interface ChildSummary { child: Person; courses: number; completedCourses: number; averageProgress: number; average: number | null; missing: number; certificates: number; dueSoon: Upcoming[]; }
export interface ChildDetail { summary: ChildSummary; courses: CourseReport[]; }

/** Assignments, marking, gradebook, report cards and parent links. */
@Injectable({ providedIn: 'root' })
export class AssignmentsApi {
  private api = inject(ApiService);
  private http = inject(HttpClient);

  forCourse(courseId: number) { return this.api.get<AssignmentView[]>(`/courses/${courseId}/assignments`); }
  get(id: number) { return this.api.get<AssignmentView>(`/assignments/${id}`); }
  create(courseId: number, body: AssignmentRequest) { return this.api.post<AssignmentView>(`/courses/${courseId}/assignments`, body); }
  update(id: number, body: AssignmentRequest) { return this.api.put<AssignmentView>(`/assignments/${id}`, body); }
  remove(id: number) { return this.api.delete(`/assignments/${id}`); }
  attach(id: number, file: File) { return this.api.upload<AssignmentView>(`/assignments/${id}/attachment`, file); }
  detach(id: number) { return this.api.delete<AssignmentView>(`/assignments/${id}/attachment`); }
  roster(id: number) { return this.api.get<Roster>(`/assignments/${id}/submissions`); }
  grade(submissionId: number, points: number, feedback: string) { return this.api.put<SubmissionView>(`/submissions/${submissionId}/grade`, { points, feedback }); }
  toGrade() { return this.api.get<SubmissionView[]>('/instructor/grading'); }
  gradebook(courseId: number) { return this.api.get<CourseGradebook>(`/courses/${courseId}/gradebook`); }
  gradebookCsv(courseId: number, name: string) { this.api.download(`/courses/${courseId}/gradebook.csv`, name); }

  mine() { return this.api.get<AssignmentView[]>('/me/assignments'); }
  submit(id: number, body: string, file: File | null) {
    const form = new FormData();
    if (body) form.append('body', body);
    if (file) form.append('file', file);
    return this.http.post<SubmissionView>(`${API}/assignments/${id}/submit`, form);
  }
  myGrades() { return this.api.get<CourseReport[]>('/me/grades'); }

  parentCode() { return this.api.post<{ code: string; expiresAt: string }>('/me/parent-code'); }
  myParents() { return this.api.get<Person[]>('/me/parents'); }
  removeParent(id: number) { return this.api.delete(`/me/parents/${id}`); }
  children() { return this.api.get<ChildSummary[]>('/parent/children'); }
  child(id: number) { return this.api.get<ChildDetail>(`/parent/children/${id}`); }
  linkChild(code: string) { return this.api.post<ChildSummary>('/parent/children', { code }); }
  unlinkChild(id: number) { return this.api.delete(`/parent/children/${id}`); }
}
