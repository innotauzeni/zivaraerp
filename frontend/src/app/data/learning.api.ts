import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { Enrollment, EnrollmentStatus, LessonProgressResponse, Page, Student } from '../core/models';

/** Enrollment and lesson progress. */
@Injectable({ providedIn: 'root' })
export class LearningApi {
  private api = inject(ApiService);

  enroll(courseId: number) { return this.api.post<Enrollment>(`/courses/${courseId}/enroll`); }
  unenroll(courseId: number) { return this.api.delete(`/courses/${courseId}/enroll`); }
  status(courseId: number) { return this.api.get<EnrollmentStatus>(`/courses/${courseId}/enrollment`, undefined, true); }
  myLearning() { return this.api.get<Enrollment[]>('/enrollments/me'); }
  saveProgress(lessonId: number, body: { completed?: boolean; positionSeconds?: number }, silent = false) {
    return this.api.put<LessonProgressResponse>(`/lessons/${lessonId}/progress`, body, silent);
  }
  students(courseId: number, opts: { q?: string; page?: number; size?: number } = {}) { return this.api.get<Page<Student>>(`/courses/${courseId}/students`, { ...opts }); }
  grant(courseId: number, userId: number) { return this.api.post<Enrollment>(`/courses/${courseId}/enrollments`, { userId }); }
}
