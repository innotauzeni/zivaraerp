package com.elearning.notification.controller;

import com.elearning.common.util.Paging;
import com.elearning.notification.service.NotificationService;
import com.elearning.notification.service.NotificationService.NotificationResponse;
import com.elearning.notification.service.NotificationService.UnreadCount;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** The signed-in user's notifications (the bell). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService notifications;

    @GetMapping
    public Page<NotificationResponse> mine(Authentication auth, @RequestParam(defaultValue = "false") boolean unread,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return notifications.mine(auth.getName(), unread, Paging.of(page, size));
    }

    @GetMapping("/unread-count")
    public UnreadCount unread(Authentication auth) {
        return notifications.unread(auth.getName());
    }

    @PostMapping("/{id}/read")
    public NotificationResponse read(@PathVariable Long id, Authentication auth) {
        return notifications.markRead(id, auth.getName());
    }

    @PostMapping("/read-all")
    public UnreadCount readAll(Authentication auth) {
        return notifications.markAllRead(auth.getName());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        notifications.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    /** Removes every notification already read. */
    @DeleteMapping("/read")
    public ResponseEntity<Void> clearRead(Authentication auth) {
        notifications.clearRead(auth.getName());
        return ResponseEntity.noContent().build();
    }
}
