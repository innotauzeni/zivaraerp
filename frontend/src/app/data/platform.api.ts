import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export type SchoolStatus = 'PROVISIONING' | 'ACTIVE' | 'SUSPENDED' | 'FAILED';
export interface School {
  id: number; code: string; name: string; dbName: string; domains: string[]; publicUrl: string | null; address: string;
  status: SchoolStatus; maxUsers: number | null; maxCourses: number | null; contactName: string | null; contactEmail: string | null;
  notes: string | null; lastError: string | null; createdAt: string; stats: Record<string, number | null>; storage: string | null;
}
export interface SchoolsOverview { platformCode: string; baseDomains: string[]; schools: School[]; }
export interface CreatedSchool { school: School; adminEmail: string; temporaryPassword: string | null; }

export type StorageProvider = 'DEFAULT' | 'S3';
export interface CopyStatus { state: 'RUNNING' | 'DONE' | 'DONE_WITH_ERRORS' | 'FAILED'; total: number; copied: number; skipped: number; failed: number;
  lastError: string | null; from: string; to: string; startedAt: string; finishedAt: string | null; }
export interface StorageView {
  provider: StorageProvider; preset: string | null; bucket: string | null; region: string | null; endpoint: string | null; accessKey: string | null;
  secretMasked: string | null; publicBaseUrl: string | null; pathStyle: boolean; keyPrefix: string | null;
  platformStorage: string; current: string; platformIsLocal: boolean; copy: CopyStatus | null;
}
export interface StorageTest { ok: boolean; message: string; steps: string[]; }

/** Platform administration (schools) and each school's file storage. */
@Injectable({ providedIn: 'root' })
export class PlatformApi {
  private api = inject(ApiService);
  schools() { return this.api.get<SchoolsOverview>('/platform/schools'); }
  createSchool(body: unknown) { return this.api.post<CreatedSchool>('/platform/schools', body); }
  updateSchool(id: number, body: unknown) { return this.api.put<School>(`/platform/schools/${id}`, body); }
  suspend(id: number) { return this.api.post<School>(`/platform/schools/${id}/suspend`, {}); }
  activate(id: number) { return this.api.post<School>(`/platform/schools/${id}/activate`, {}); }
  deleteSchool(id: number, confirm: string) { return this.api.delete<void>(`/platform/schools/${id}?confirm=${encodeURIComponent(confirm)}`); }

  impersonateInSchool(id: number, email: string) {
    return this.api.post<{ accessToken: string; fullName: string; email: string; schoolAddress: string }>(`/platform/schools/${id}/impersonate`, { email: email || null });
  }
  impersonationLog() { return this.api.get<{ id: number; actorEmail: string; targetEmail: string; targetName: string; school: string; reason: string | null; startedAt: string }[]>('/admin/impersonations'); }

  storage() { return this.api.get<StorageView>('/admin/storage'); }
  saveStorage(body: unknown) { return this.api.put<StorageView>('/admin/storage', body); }
  testStorage(body: unknown) { return this.api.post<StorageTest>('/admin/storage/test', body); }
  copyStatus() { return this.api.get<CopyStatus | null>('/admin/storage/copy'); }
}
