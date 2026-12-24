package com.elearning.auth.service;

import com.elearning.auth.entity.LoginEvent;
import com.elearning.auth.repository.LoginEventRepository;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/** Records sign-in attempts and blocks an email after too many failures in a short window. */
@Service
@RequiredArgsConstructor
public class LoginAuditService {
    private final LoginEventRepository eventRepository;
    private final UserRepository userRepository;

    @Value("${app.security.max-failed-logins:5}")
    private int maxFailures;

    @Value("${app.security.lockout-minutes:15}")
    private int lockoutMinutes;

    /** Own transaction, so a failed attempt is stored even though the login request fails. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String email, boolean success, String reason, String ip, String userAgent) {
        LoginEvent e = new LoginEvent();
        e.setEmail(email);
        e.setSuccess(success);
        e.setReason(reason);
        e.setIpAddress(ip);
        e.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(255, userAgent.length())));
        userRepository.findByEmail(email).ifPresent(u -> {
            e.setUser(u);
            if (success) u.setLastLoginAt(e.getCreatedAt());
        });
        eventRepository.save(e);
    }

    /** Failures since the last successful login within the window; too many -> 429. */
    @Transactional(readOnly = true)
    public void requireNotLocked(String email) {
        LocalDateTime since = LocalDateTime.now().minusMinutes(lockoutMinutes);
        LocalDateTime lastOk = eventRepository.lastSuccess(email);
        if (lastOk != null && lastOk.isAfter(since)) since = lastOk;
        if (eventRepository.countFailuresSince(email, since) >= maxFailures) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Try again in " + lockoutMinutes + " minutes.");
        }
    }
}
