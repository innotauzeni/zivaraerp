package com.elearning.notification.service;

import com.elearning.mail.EmailTemplates;
import com.elearning.mail.MailService;
import com.elearning.notification.entity.NotificationType;
import com.elearning.settings.SiteSettingsService;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Also emails the notifications people care about (announcements, answers, receipts, certificates, invitations,
 * payouts, review replies, new questions) to users who keep "email me" switched on. Enrollment pings are in-app only.
 */
@Component
@RequiredArgsConstructor
public class NotificationMailer {
    private static final Set<NotificationType> EMAILED = EnumSet.of(NotificationType.ANNOUNCEMENT, NotificationType.ANSWER,
            NotificationType.CERTIFICATE, NotificationType.INVITATION, NotificationType.ORDER, NotificationType.PAYOUT,
            NotificationType.REVIEW_REPLY, NotificationType.QUESTION,
            NotificationType.ASSIGNMENT, NotificationType.GRADE);
    private static final Map<NotificationType, String> BUTTONS = Map.of(
            NotificationType.ANNOUNCEMENT, "Read the announcement", NotificationType.ANSWER, "See the answer",
            NotificationType.CERTIFICATE, "View my certificate", NotificationType.INVITATION, "View invitation",
            NotificationType.ORDER, "View my order", NotificationType.PAYOUT, "View earnings",
            NotificationType.REVIEW_REPLY, "See the reply", NotificationType.QUESTION, "Answer the question",
            NotificationType.ASSIGNMENT, "Open the assignment", NotificationType.GRADE, "See the mark");

    private final MailService mail;
    private final SiteSettingsService settings;
    private final UserRepository users;

    public void emailUser(User user, NotificationType type, String title, String body, String link) {
        if (!EMAILED.contains(type) || !mail.isEnabled() || user == null) return;
        if (!user.isEmailNotifications() || user.getStatus() != AccountStatus.ACTIVE) return;
        mail.send(user.getEmail(), "notification-" + type.name().toLowerCase(Locale.ROOT), content(user, type, title, body, link));
    }

    public void emailUsers(Collection<Long> userIds, Long exceptUserId, NotificationType type, String title, String body, String link) {
        if (!EMAILED.contains(type) || !mail.isEnabled() || userIds.isEmpty()) return;
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().filter(id -> !id.equals(exceptUserId)).toList();
        for (User u : users.findAllById(ids)) emailUser(u, type, title, body, link);
    }

    private EmailTemplates.Content content(User u, NotificationType type, String title, String body, String link) {
        String first = u.getFullName() == null || u.getFullName().isBlank() ? "there" : u.getFullName().trim().split("\\s+")[0];
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add("Hi " + first + ",");
        if (body != null && !body.isBlank()) paragraphs.add(body);
        return new EmailTemplates.Content(title, paragraphs, BUTTONS.getOrDefault(type, "Open " + settings.get().siteName()),
                link == null ? settings.get().publicUrl() : settings.get().link(link),
                "You can switch these emails off under My profile → Email notifications.");
    }
}
