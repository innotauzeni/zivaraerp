import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export interface Tutor { userId: number; name: string; avatarUrl: string | null; headline: string; bio: string | null; subjects: string[]; classLevels: string[];
  classLabels: string[]; mode: 'ONLINE' | 'IN_PERSON' | 'BOTH'; location: string | null; rateText: string | null; experienceYears: number | null;
  qualifications: string | null; active: boolean; acceptedTotal: number; since: string; }
export interface TutorRequest { id: number; name: string; phone: string; email: string | null; subject: string; classLevel: string | null; classLabel: string;
  reason: string; status: 'NEW' | 'ACCEPTED' | 'DECLINED'; createdAt: string; decidedAt: string | null; contactVisible: boolean; }
export interface TutorPackage { id: number; name: string; coins: number; acceptances: number; active: boolean; sortOrder: number; }
export interface MyTutoring { profile: Tutor | null; credits: number; newRequests: number; requests: TutorRequest[]; packages: TutorPackage[]; coinBalance: number; }
export interface StudentRequest { id: number; tutorId: number; tutorName: string; subject: string; status: string; createdAt: string; tutorPhone: string | null; }

@Injectable({ providedIn: 'root' })
export class TutorsApi {
  private api = inject(ApiService);
  search(p: { q?: string; subject?: string; classLevel?: string | null; mode?: string; location?: string }) { return this.api.get<Tutor[]>('/tutors', p); }
  get(id: number) { return this.api.get<Tutor>(`/tutors/${id}`); }
  request(id: number, body: unknown) { return this.api.post<{ sent: boolean; tutor: string }>(`/tutors/${id}/requests`, body); }
  myRequests() { return this.api.get<StudentRequest[]>('/me/tutor-requests'); }
  mine() { return this.api.get<MyTutoring>('/tutoring'); }
  saveProfile(body: unknown) { return this.api.put<Tutor>('/tutoring/profile', body); }
  buyPackage(id: number) { return this.api.post<MyTutoring>(`/tutoring/packages/${id}/buy`); }
  accept(id: number) { return this.api.post<TutorRequest>(`/tutoring/requests/${id}/accept`); }
  decline(id: number) { return this.api.post<TutorRequest>(`/tutoring/requests/${id}/decline`); }
  packages() { return this.api.get<TutorPackage[]>('/admin/tutor-packages'); }
  savePackage(p: Partial<TutorPackage>) { return p.id ? this.api.put<TutorPackage>(`/admin/tutor-packages/${p.id}`, p) : this.api.post<TutorPackage>('/admin/tutor-packages', p); }
}
