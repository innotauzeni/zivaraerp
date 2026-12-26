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

export interface JobOffer { id: number; tutorId: number; tutorName: string; avatarUrl: string | null; headline: string; acceptedTotal: number; experienceYears: number | null;
  price: number; message: string | null; status: 'PENDING' | 'ACCEPTED' | 'REJECTED'; createdAt: string; tutorPhone: string | null; }
export interface MyJob { id: number; subject: string; classLevel: string | null; classLabel: string; details: string; mode: string; location: string | null; offeredPrice: number;
  currency: string; lessonsPerWeek: number | null; status: 'OPEN' | 'ASSIGNED' | 'CANCELLED' | 'EXPIRED'; createdAt: string; expiresAt: string; offers: JobOffer[]; }
export interface MyOffer { id: number; jobId: number; subject: string; classLabel: string; price: number; currency: string; message: string | null;
  status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN'; createdAt: string; learnerName: string; learnerPhone: string | null; commissionCoins: number | null; }
export interface BoardJob { id: number; learnerFirstName: string; subject: string; classLevel: string | null; classLabel: string; details: string; mode: string; location: string | null;
  offeredPrice: number; currency: string; lessonsPerWeek: number | null; createdAt: string; expiresAt: string; offerCount: number; myOffer: MyOffer | null; commissionAtOfferedPrice: number; }
export interface Board { jobs: BoardJob[]; myOffers: MyOffer[]; coinBalance: number; commissionPercent: number; commissionMinCoins: number; coinsPerUnit: number; zwgRate: number; }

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
  postJob(body: unknown) { return this.api.post<MyJob>('/tutor-jobs', body); }
  myJobs() { return this.api.get<MyJob[]>('/tutor-jobs/mine'); }
  cancelJob(id: number) { return this.api.post<MyJob>(`/tutor-jobs/${id}/cancel`); }
  acceptOffer(jobId: number, offerId: number) { return this.api.post<MyJob>(`/tutor-jobs/${jobId}/offers/${offerId}/accept`); }
  board(p: { subject?: string; classLevel?: string | null } = {}) { return this.api.get<Board>('/tutoring/board', p); }
  offer(jobId: number, body: { price: number; message: string }) { return this.api.put<Board>(`/tutoring/board/${jobId}/offer`, body); }
  withdraw(offerId: number) { return this.api.post<Board>(`/tutoring/offers/${offerId}/withdraw`); }
}
