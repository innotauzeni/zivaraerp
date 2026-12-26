import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  Category, Course, CourseRequest, HomeData, InstructorProfile, CourseStatus, Curriculum, CurriculumSection, Lesson, LessonRequest, Page,
} from '../core/models';

/** Categories, courses, curriculum (sections & lessons). */
@Injectable({ providedIn: 'root' })
export class CatalogApi {
  private api = inject(ApiService);

  // public landing
  home() { return this.api.get<HomeData>('/catalog/home'); }
  instructor(id: number) { return this.api.get<InstructorProfile>(`/instructors/${id}`); }

  // categories
  categories() { return this.api.get<Category[]>('/categories'); }
  saveCategory(body: { name: string; description: string | null }, id?: number) {
    return id ? this.api.put<Category>(`/categories/${id}`, body) : this.api.post<Category>('/categories', body);
  }
  deleteCategory(id: number) { return this.api.delete(`/categories/${id}`); }

  // courses
  search(p: { q?: string; categoryId?: number | null; educationLevel?: string | null; classLevel?: string | null; page?: number; size?: number }) {
    return this.api.get<Page<Course>>('/courses', p);
  }
  adminCourses(p: { q?: string; status?: CourseStatus | null; page?: number; size?: number }) {
    return this.api.get<Page<Course>>('/courses/admin', p);
  }
  mine(page = 0, size = 50) { return this.api.get<Page<Course>>('/courses/mine', { page, size }); }
  course(id: number) { return this.api.get<Course>(`/courses/${id}`); }
  saveCourse(body: CourseRequest, id?: number) {
    return id ? this.api.put<Course>(`/courses/${id}`, body) : this.api.post<Course>('/courses', body);
  }
  setPublished(id: number, published: boolean) {
    return this.api.post<Course>(`/courses/${id}/${published ? 'publish' : 'unpublish'}`);
  }
  deleteCourse(id: number) { return this.api.delete(`/courses/${id}`); }
  uploadThumbnail(id: number, file: File) { return this.api.upload<Course>(`/courses/${id}/thumbnail`, file); }

  // curriculum
  curriculum(courseId: number) { return this.api.get<Curriculum>(`/courses/${courseId}/curriculum`); }
  addSection(courseId: number, title: string) { return this.api.post<CurriculumSection>(`/courses/${courseId}/sections`, { title }); }
  renameSection(id: number, title: string) { return this.api.put<CurriculumSection>(`/sections/${id}`, { title }); }
  deleteSection(id: number) { return this.api.delete(`/sections/${id}`); }
  reorderSections(courseId: number, ids: number[]) { return this.api.put(`/courses/${courseId}/sections/order`, { ids }); }
  addLesson(sectionId: number, body: LessonRequest) { return this.api.post<Lesson>(`/sections/${sectionId}/lessons`, body); }
  updateLesson(id: number, body: LessonRequest) { return this.api.put<Lesson>(`/lessons/${id}`, body); }
  deleteLesson(id: number) { return this.api.delete(`/lessons/${id}`); }
  reorderLessons(sectionId: number, ids: number[]) { return this.api.put(`/sections/${sectionId}/lessons/order`, { ids }); }
  uploadVideo(lessonId: number, file: File, durationSeconds?: number) {
    return this.api.upload<Lesson>(`/lessons/${lessonId}/video`, file, { durationSeconds });
  }
  uploadCaptions(lessonId: number, file: File) { return this.api.upload<Lesson>(`/lessons/${lessonId}/captions`, file); }
  removeVideo(lessonId: number) { return this.api.delete<Lesson>(`/lessons/${lessonId}/video`); }
}
