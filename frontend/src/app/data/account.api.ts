import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { LoginEvent, Page, Profile, Session } from '../core/models';

/** The signed-in user's own account. */
@Injectable({ providedIn: 'root' })
export class AccountApi {
  private api = inject(ApiService);

  profile() { return this.api.get<Profile>('/account/profile'); }
  saveProfile(body: { fullName: string; headline: string | null; bio: string | null; phone: string | null }) {
    return this.api.put<Profile>('/account/profile', body);
  }
  changePassword(currentPassword: string, newPassword: string) {
    return this.api.put<void>('/account/password', { currentPassword, newPassword });
  }
  uploadAvatar(file: File) { return this.api.upload<Profile>('/account/avatar', file); }
  removeAvatar() { return this.api.delete<Profile>('/account/avatar'); }
  sessions() { return this.api.get<Session[]>('/account/sessions'); }
  revokeSession(id: number) { return this.api.delete(`/account/sessions/${id}`); }
  revokeAllSessions() { return this.api.delete('/account/sessions'); }
  logins(page = 0, size = 20) { return this.api.get<Page<LoginEvent>>('/account/logins', { page, size }); }
}
