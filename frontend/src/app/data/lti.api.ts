import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';

export interface LtiConfig {
  toolLoginUrl: string; toolLaunchUrl: string; toolRedirectUrl: string; toolDeepLinkUrl: string; jwksUrl: string;
  platformIssuer: string; platformAuthUrl: string; platformJwksUrl: string; xapiEndpoint: string;
}
export interface LtiPlatform {
  id: number; name: string; issuer: string; clientId: string; deploymentIds: string | null; authLoginUrl: string;
  authTokenUrl: string | null; jwksUrl: string; active: boolean; lastLaunchAt: string | null;
}
export type LtiPlatformRequest = Omit<LtiPlatform, 'id' | 'lastLaunchAt'>;
export interface LtiTool {
  id: number; name: string; clientId: string; deploymentId: string; loginUrl: string; launchUrl: string; redirectUris: string | null;
  jwksUrl: string | null; customParams: string | null; sendEmail: boolean; active: boolean;
}
export type LtiToolRequest = Omit<LtiTool, 'id' | 'clientId' | 'deploymentId'>;
export interface LtiLink { id: number; platform: string; userName: string; email: string; course: string | null; lastScore: number | null; lastSentAt: string | null; lastError: string | null; }
export interface LaunchForm { action: string; fields: Record<string, string>; toolName: string; }
export interface DeepLinkCourse { id: number; title: string; thumbnailUrl: string | null; classLevel: string | null; }
export interface XapiForwarding { enabled: boolean; endpoint: string | null; username: string | null; hasPassword: boolean; lastError: string | null; sentTotal: number; }
export interface XapiRow {
  id: string; userId: number | null; userName: string | null; lessonId: number | null; courseId: number | null; verb: string; object: string;
  scoreScaled: number | null; success: boolean | null; completion: boolean | null; source: 'CONTENT' | 'ZIVARA'; storedAt: string;
}

@Injectable({ providedIn: 'root' })
export class LtiApi {
  private api = inject(ApiService);
  config() { return this.api.get<LtiConfig>('/lti/config'); }
  platforms() { return this.api.get<LtiPlatform[]>('/admin/lti/platforms'); }
  savePlatform(id: number | null, body: LtiPlatformRequest) {
    return id ? this.api.put<LtiPlatform>(`/admin/lti/platforms/${id}`, body) : this.api.post<LtiPlatform>('/admin/lti/platforms', body);
  }
  deletePlatform(id: number) { return this.api.delete<void>(`/admin/lti/platforms/${id}`); }
  links() { return this.api.get<LtiLink[]>('/admin/lti/links'); }
  tools() { return this.api.get<LtiTool[]>('/admin/lti/tools'); }
  toolChoices() { return this.api.get<{ id: number; name: string }[]>('/lti/tools'); }
  saveTool(id: number | null, body: LtiToolRequest) {
    return id ? this.api.put<LtiTool>(`/admin/lti/tools/${id}`, body) : this.api.post<LtiTool>('/admin/lti/tools', body);
  }
  deleteTool(id: number) { return this.api.delete<void>(`/admin/lti/tools/${id}`); }
  launch(lessonId: number) { return this.api.post<LaunchForm>(`/lessons/${lessonId}/lti/launch`, {}); }
  deepLinkCourses(session: string) { return this.api.get<DeepLinkCourse[]>('/lti/deeplink/courses', { session }, true); }
  deepLinkRespond(session: string, courseIds: number[]) { return this.api.post<{ returnUrl: string; jwt: string }>('/lti/deeplink/respond', { session, courseIds }); }
  forwarding() { return this.api.get<XapiForwarding>('/admin/xapi/forwarding'); }
  saveForwarding(body: { enabled: boolean; endpoint: string; username: string; password: string | null }) { return this.api.put<XapiForwarding>('/admin/xapi/forwarding', body); }
  statements(limit = 100) { return this.api.get<XapiRow[]>('/admin/xapi/statements', { limit }); }
}

/** Posts a form (LTI launches, Deep Linking returns) so the browser navigates with a POST body. */
export function postForm(action: string, fields: Record<string, string>, target = '_self') {
  const f = document.createElement('form');
  f.method = 'POST'; f.action = action; f.target = target; f.style.display = 'none';
  for (const [k, v] of Object.entries(fields)) {
    const i = document.createElement('input'); i.type = 'hidden'; i.name = k; i.value = v; f.appendChild(i);
  }
  document.body.appendChild(f); f.submit(); f.remove();
}
