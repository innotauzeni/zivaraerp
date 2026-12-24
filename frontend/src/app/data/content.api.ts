import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  AssessmentDetail, AssessmentRequest, AssessmentSummary, AttemptResult, AttemptView, CertificateStatus, CertificateView,
  ImportResult, LearnerAssessment, Page, QuestionRequest, QuestionView, Reel, ResourceView, ResultRow, Review, ReviewSummary,
} from '../core/models';

/** Reviews, quizzes & exams, certificates, lesson files and reels. */
@Injectable({ providedIn: 'root' })
export class ContentApi {
  private api = inject(ApiService);

  // reviews
  reviewSummary(courseId: number) { return this.api.get<ReviewSummary>(`/courses/${courseId}/reviews/summary`); }
  reviews(courseId: number, page = 0, rating?: number | null) {
    return this.api.get<Page<Review>>(`/courses/${courseId}/reviews`, { page, size: 10, rating });
  }
  saveReview(courseId: number, rating: number, comment: string | null) {
    return this.api.put<Review>(`/courses/${courseId}/reviews/mine`, { rating, comment });
  }
  deleteReview(courseId: number) { return this.api.delete(`/courses/${courseId}/reviews/mine`); }
  reply(reviewId: number, reply: string) { return this.api.post<Review>(`/reviews/${reviewId}/reply`, { reply }); }

  // quizzes & exams — instructor
  courseAssessments(courseId: number) { return this.api.get<AssessmentSummary[]>(`/courses/${courseId}/assessments`); }
  myAssessments() { return this.api.get<AssessmentSummary[]>('/assessments/mine'); }
  createAssessment(courseId: number, body: AssessmentRequest) { return this.api.post<AssessmentSummary>(`/courses/${courseId}/assessments`, body); }
  updateAssessment(id: number, body: AssessmentRequest) { return this.api.put<AssessmentSummary>(`/assessments/${id}`, body); }
  deleteAssessment(id: number) { return this.api.delete(`/assessments/${id}`); }
  manage(id: number) { return this.api.get<AssessmentDetail>(`/assessments/${id}/manage`); }
  saveQuestion(body: QuestionRequest, assessmentId: number, questionId?: number) {
    return questionId ? this.api.put<QuestionView>(`/questions/${questionId}`, body)
      : this.api.post<QuestionView>(`/assessments/${assessmentId}/questions`, body);
  }
  deleteQuestion(id: number) { return this.api.delete(`/questions/${id}`); }
  importQuestions(id: number, file: File) { return this.api.upload<ImportResult>(`/assessments/${id}/questions/import`, file); }
  downloadTemplate() { this.api.download('/assessments/template', 'questions-template.xlsx'); }
  results(id: number) { return this.api.get<ResultRow[]>(`/assessments/${id}/results`); }
  exportResults(id: number, name: string) { this.api.download(`/assessments/${id}/results/export`, `${name}-marks.xlsx`); }

  // quizzes & exams — learner
  assessment(id: number) { return this.api.get<LearnerAssessment>(`/assessments/${id}`); }
  courseExams(courseId: number) { return this.api.get<LearnerAssessment[]>(`/courses/${courseId}/exams`, undefined, true); }
  start(id: number) { return this.api.post<AttemptView>(`/assessments/${id}/attempts`); }
  submit(attemptId: number, answers: { questionId: number; optionIds: number[] }[]) {
    return this.api.post<AttemptResult>(`/attempts/${attemptId}/submit`, { answers });
  }
  attempt(id: number) { return this.api.get<AttemptResult>(`/attempts/${id}`); }
  myAttempts(id: number) { return this.api.get<AttemptResult[]>(`/assessments/${id}/attempts/mine`); }

  // certificates
  certificateStatus(courseId: number) { return this.api.get<CertificateStatus>(`/courses/${courseId}/certificate`, undefined, true); }
  claimCertificate(courseId: number) { return this.api.post<CertificateView>(`/courses/${courseId}/certificate`); }
  myCertificates() { return this.api.get<CertificateView[]>('/certificates/mine'); }
  verify(code: string) { return this.api.get<CertificateView>(`/certificates/${encodeURIComponent(code)}/verify`, undefined, true); }
  pdfUrl(code: string, download = false) { return `/api/certificates/${encodeURIComponent(code)}/pdf${download ? '?download=true' : ''}`; }

  // lesson files
  uploadResource(lessonId: number, file: File) { return this.api.upload<ResourceView>(`/lessons/${lessonId}/resources`, file); }
  deleteResource(id: number) { return this.api.delete(`/resources/${id}`); }
  resourceLink(id: number) { return this.api.get<{ url: string; fileName: string }>(`/resources/${id}/link`); }

  // reels
  reels(page = 0, courseId?: number | null) { return this.api.get<Page<Reel>>('/reels', { page, size: 6, courseId }); }
  myReels() { return this.api.get<Page<Reel>>('/reels/mine'); }
  postReel(file: File, caption: string | null, courseId: number | null, durationSeconds: number | null) {
    return this.api.upload<Reel>('/reels', file, { caption, courseId, durationSeconds });
  }
  deleteReel(id: number) { return this.api.delete(`/reels/${id}`); }
  likeReel(id: number) { return this.api.post<{ liked: boolean; likes: number }>(`/reels/${id}/like`); }
  viewReel(id: number) { return this.api.post<void>(`/reels/${id}/view`, {}, true); }
}
