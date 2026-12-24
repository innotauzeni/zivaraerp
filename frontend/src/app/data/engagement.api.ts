import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { Announcement, AppNotification, Course, Page, QaAnswer, QaQuestion, QaThread } from '../core/models';

/** Notifications, wishlist, course announcements and Q&A. */
@Injectable({ providedIn: 'root' })
export class EngagementApi {
  private api = inject(ApiService);

  // notifications
  notifications(page = 0, size = 20, unread = false) { return this.api.get<Page<AppNotification>>('/notifications', { page, size, unread }); }
  unreadCount() { return this.api.get<{ count: number }>('/notifications/unread-count', undefined, true); }
  markRead(id: number) { return this.api.post<AppNotification>(`/notifications/${id}/read`, {}, true); }
  markAllRead() { return this.api.post<{ count: number }>('/notifications/read-all'); }
  deleteNotification(id: number) { return this.api.delete(`/notifications/${id}`); }
  clearRead() { return this.api.delete('/notifications/read'); }

  // wishlist
  wishlist(page = 0, size = 12) { return this.api.get<Page<Course>>('/wishlist', { page, size }); }
  wishlistIds() { return this.api.get<number[]>('/wishlist/ids', undefined, true); }
  addToWishlist(courseId: number) { return this.api.put<number[]>(`/wishlist/${courseId}`); }
  removeFromWishlist(courseId: number) { return this.api.delete<number[]>(`/wishlist/${courseId}`); }

  // announcements
  announcements(courseId: number, page = 0, size = 10) {
    return this.api.get<Page<Announcement>>(`/courses/${courseId}/announcements`, { page, size });
  }
  postAnnouncement(courseId: number, body: { title: string; body: string }) {
    return this.api.post<Announcement>(`/courses/${courseId}/announcements`, body);
  }
  updateAnnouncement(id: number, body: { title: string; body: string }) { return this.api.put<Announcement>(`/announcements/${id}`, body); }
  deleteAnnouncement(id: number) { return this.api.delete(`/announcements/${id}`); }

  // Q&A
  questions(courseId: number, opts: { lessonId?: number | null; q?: string; filter?: 'all' | 'unanswered' | 'mine'; page?: number; size?: number }) {
    return this.api.get<Page<QaQuestion>>(`/courses/${courseId}/qa`, { ...opts });
  }
  ask(courseId: number, body: { lessonId: number | null; title: string; body: string }) {
    return this.api.post<QaQuestion>(`/courses/${courseId}/qa`, body);
  }
  thread(id: number) { return this.api.get<QaThread>(`/qa/questions/${id}`); }
  answer(id: number, body: string) { return this.api.post<QaAnswer>(`/qa/questions/${id}/answers`, { body }); }
  resolve(id: number, resolved: boolean) { return this.api.put<QaQuestion>(`/qa/questions/${id}/resolved`, { resolved }); }
  deleteQuestion(id: number) { return this.api.delete(`/qa/questions/${id}`); }
  deleteAnswer(id: number) { return this.api.delete(`/qa/answers/${id}`); }
  inbox(opts: { courseId?: number | null; unanswered?: boolean; q?: string; page?: number; size?: number }) {
    return this.api.get<Page<QaQuestion>>('/instructor/qa', { ...opts });
  }
  inboxCount() { return this.api.get<{ awaiting: number }>('/instructor/qa/count', undefined, true); }
}
