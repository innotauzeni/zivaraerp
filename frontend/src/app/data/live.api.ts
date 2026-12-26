import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export interface LiveSession {
  id: number; hostId: number; hostName: string; courseId: number | null; courseTitle: string | null; title: string; description: string | null;
  scheduledAt: string | null; durationMinutes: number | null; status: 'SCHEDULED' | 'LIVE' | 'ENDED'; startedAt: string | null; endedAt: string | null;
  priceCoins: number; isHost: boolean; hasTicket: boolean; online: number; attended: number;
}
export interface LiveAttendee { userId: number; name: string; email: string; firstJoined: string; lastLeft: string | null; minutes: number; joins: number; }

@Injectable({ providedIn: 'root' })
export class LiveApi {
  private api = inject(ApiService);
  list() { return this.api.get<LiveSession[]>('/live/sessions'); }
  get(id: number) { return this.api.get<LiveSession>(`/live/sessions/${id}`); }
  create(body: unknown) { return this.api.post<LiveSession>('/live/sessions', body); }
  update(id: number, body: unknown) { return this.api.put<LiveSession>(`/live/sessions/${id}`, body); }
  remove(id: number) { return this.api.delete(`/live/sessions/${id}`); }
  start(id: number) { return this.api.post<LiveSession>(`/live/sessions/${id}/start`); }
  end(id: number) { return this.api.post<LiveSession>(`/live/sessions/${id}/end`); }
  ticket(id: number) { return this.api.post<{ ticket: string; role: string; sessionId: number; title: string }>(`/live/sessions/${id}/ticket`); }
  buy(id: number) { return this.api.post<LiveSession>(`/live/sessions/${id}/buy`); }
  attendance(id: number) { return this.api.get<LiveAttendee[]>(`/live/sessions/${id}/attendance`); }
}
