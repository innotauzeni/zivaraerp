import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { Branding } from '../core/branding.service';
import { Page } from '../core/models';

export type SmtpSecurity = 'STARTTLS' | 'SSL' | 'NONE';
export interface AdminSettings {
  branding: Branding; mailEnabled: boolean; smtpHost: string | null; smtpPort: number | null; smtpUsername: string | null;
  smtpPasswordSet: boolean; smtpSecurity: SmtpSecurity; mailFromAddress: string | null; mailFromName: string | null; mailTestRecipient: string | null;
}
export interface EmailLogEntry { id: number; toAddress: string; originalTo: string | null; subject: string; template: string;
  status: 'SENT' | 'FAILED' | 'SKIPPED'; error: string | null; createdAt: string; }

/** Admin: white-label branding and email (SMTP). */
@Injectable({ providedIn: 'root' })
export class SettingsApi {
  private api = inject(ApiService);
  get() { return this.api.get<AdminSettings>('/admin/settings'); }
  save(body: unknown) { return this.api.put<AdminSettings>('/admin/settings', body); }
  uploadLogo(file: File) { return this.api.upload<Branding>('/admin/settings/logo', file); }
  removeLogo() { return this.api.delete<Branding>('/admin/settings/logo'); }
  testEmail(to: string) { return this.api.post<{ sent: boolean; error: string | null; deliveredTo: string }>('/admin/settings/test-email', { to }); }
  log(opts: { status?: string; q?: string; page?: number; size?: number }) { return this.api.get<Page<EmailLogEntry>>('/admin/settings/email-log', { ...opts }); }
}
