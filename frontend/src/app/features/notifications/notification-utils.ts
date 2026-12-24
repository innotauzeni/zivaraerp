import { Router } from '@angular/router';
import { AppNotification } from '../../core/models';

const ICONS: Record<string, string> = {
  ENROLLMENT: 'user-plus', REVIEW: 'star', REVIEW_REPLY: 'message-circle', CERTIFICATE: 'award', INVITATION: 'building-2',
  ANNOUNCEMENT: 'megaphone', QUESTION: 'messages-square', ANSWER: 'message-circle', ORDER: 'receipt', PAYOUT: 'banknote', SYSTEM: 'info',
};

export function notificationIcon(n: Pick<AppNotification, 'type'>): string {
  return ICONS[n.type] ?? 'bell';
}

/** Navigates to an in-app link such as "/learn/12?tab=qa&question=5" (external links are ignored). */
export function openNotificationLink(router: Router, link: string | null) {
  if (!link || !link.startsWith('/')) return;
  router.navigateByUrl(link);
}
