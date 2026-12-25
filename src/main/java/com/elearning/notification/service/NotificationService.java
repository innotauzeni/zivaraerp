package com.elearning.notification.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.notification.entity.Notification;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.repository.NotificationRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Writes and reads in-app notifications. Other services call {@link #notify} inside their own transaction,
 * so a notification only exists if the action that caused it was committed.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationRepository repository;
    private final UserRepository userRepository;
    private final NotificationMailer mailer;

    public record NotificationResponse(Long id, NotificationType type, String title, String body, String link,
                                       boolean read, LocalDateTime createdAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getLink(),
                    n.getReadAt() != null, n.getCreatedAt());
        }
    }

    public record UnreadCount(long count) {
    }

    // ---------- writing ----------

    @Transactional
    public void notify(User user, NotificationType type, String title, String body, String link) {
        if (user == null) return;
        repository.save(build(user, type, title, body, link));
        mailer.emailUser(user, type, title, body, link);
    }

    /** Fan-out to many users (e.g. an announcement to every learner); skips {@code exceptUserId}. */
    @Transactional
    public int notifyAll(Collection<Long> userIds, Long exceptUserId, NotificationType type, String title, String body, String link) {
        List<Notification> batch = new ArrayList<>();
        userIds.stream().filter(Objects::nonNull).distinct().filter(id -> !id.equals(exceptUserId))
                .forEach(id -> batch.add(build(userRepository.getReferenceById(id), type, title, body, link)));
        repository.saveAll(batch);
        mailer.emailUsers(userIds, exceptUserId, type, title, body, link);
        return batch.size();
    }

    private static Notification build(User user, NotificationType type, String title, String body, String link) {
        Notification n = new Notification();
        n.setUser(user);
        n.setType(type);
        n.setTitle(clip(title, 200));
        n.setBody(clip(body, 1000));
        n.setLink(clip(link, 300));
        return n;
    }

    private static String clip(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    // ---------- reading (the signed-in user) ----------

    @Transactional(readOnly = true)
    public Page<NotificationResponse> mine(String email, boolean unreadOnly, Pageable pageable) {
        Long userId = userId(email);
        Page<Notification> page = unreadOnly
                ? repository.findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(userId, pageable)
                : repository.findByUserIdOrderByCreatedAtDescIdDesc(userId, pageable);
        return page.map(NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public UnreadCount unread(String email) {
        return new UnreadCount(repository.countByUserIdAndReadAtIsNull(userId(email)));
    }

    @Transactional
    public NotificationResponse markRead(Long id, String email) {
        Notification n = repository.findByIdAndUserId(id, userId(email))
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (n.getReadAt() == null) n.setReadAt(LocalDateTime.now());
        return NotificationResponse.from(n);
    }

    @Transactional
    public UnreadCount markAllRead(String email) {
        repository.markAllRead(userId(email), LocalDateTime.now());
        return new UnreadCount(0);
    }

    @Transactional
    public void delete(Long id, String email) {
        repository.findByIdAndUserId(id, userId(email)).ifPresent(repository::delete);
    }

    @Transactional
    public void clearRead(String email) {
        repository.deleteRead(userId(email));
    }

    private Long userId(String email) {
        return userRepository.findByEmail(email).map(User::getId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
