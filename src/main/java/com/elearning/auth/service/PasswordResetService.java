package com.elearning.auth.service;

import com.elearning.auth.entity.PasswordResetToken;
import com.elearning.auth.repository.PasswordResetTokenRepository;
import com.elearning.auth.repository.RefreshTokenRepository;
import com.elearning.mail.EmailTemplates;
import com.elearning.mail.MailService;
import com.elearning.settings.SiteSettingsService;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Self-service password reset and "welcome — set your password" links. Tokens are random, single-use, short-lived,
 * and only their SHA-256 hash is stored. Requests never reveal whether an email address has an account.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RESET_MINUTES = 60;
    private static final int WELCOME_HOURS = 72;
    private static final int MAX_REQUESTS_PER_HOUR = 3;

    private final PasswordResetTokenRepository tokens;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final MailService mail;
    private final SiteSettingsService settings;

    public record TokenInfo(boolean valid, String email, String purpose) {
    }

    /** "Forgot password": emails a reset link if the account exists and is active. Always succeeds from the caller's view. */
    @Transactional
    public void requestReset(String rawEmail, String ip) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        User user = users.findByEmail(email).orElse(null);
        if (user == null || user.getStatus() != AccountStatus.ACTIVE) {
            log.info("Password reset requested for unknown/inactive account");
            return;
        }
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), LocalDateTime.now().minusHours(1)) >= MAX_REQUESTS_PER_HOUR) {
            log.info("Password reset rate limit reached for user {}", user.getId());
            return;
        }
        String link = issue(user, PasswordResetToken.Purpose.RESET, LocalDateTime.now().plusMinutes(RESET_MINUTES), ip);
        mail.send(user.getEmail(), "password-reset", new EmailTemplates.Content("Reset your password",
                List.of("Hi " + firstName(user) + ",",
                        "We received a request to reset the password for your " + settings.get().siteName() + " account. Click the button below to choose a new one."),
                "Choose a new password", link,
                "This link works once and expires in " + RESET_MINUTES + " minutes. If you didn't ask for it, you can ignore this email — your password stays the same."));
    }

    /** Account created by an admin or a connector: email a link to set the first password (no password ever travels by email). */
    @Transactional
    public void sendWelcome(User user) {
        if (!mail.isEnabled()) return;
        String link = issue(user, PasswordResetToken.Purpose.WELCOME, LocalDateTime.now().plusHours(WELCOME_HOURS), null);
        mail.send(user.getEmail(), "welcome-invite", new EmailTemplates.Content("Welcome to " + settings.get().siteName(),
                List.of("Hi " + firstName(user) + ",",
                        "An account has been created for you on " + settings.get().siteName() + ". Set your password to sign in and start learning.",
                        "Your sign-in email is " + user.getEmail() + "."),
                "Set my password", link, "This link expires in " + WELCOME_HOURS + " hours. Afterwards, use “Forgot password” on the sign-in page."));
    }

    /** Self-registration: a friendly hello (they already chose a password). */
    public void sendRegistrationWelcome(User user) {
        mail.send(user.getEmail(), "welcome", new EmailTemplates.Content("Welcome to " + settings.get().siteName() + "!",
                List.of("Hi " + firstName(user) + ",",
                        "Your account is ready. Browse the catalogue, enrol in a course and learn at your own pace — on your phone or computer.",
                        settings.get().tagline()),
                "Explore courses", settings.get().link("/courses"), null));
    }

    @Transactional(readOnly = true)
    public TokenInfo check(String token) {
        PasswordResetToken t = find(token);
        if (t == null) return new TokenInfo(false, null, null);
        return new TokenInfo(true, maskEmail(t.getUser().getEmail()), t.getPurpose().name());
    }

    /** Sets the new password, burns the link (and any other open links), and signs the user out everywhere. */
    @Transactional
    public void reset(String token, String newPassword) {
        PasswordResetToken t = find(token);
        if (t == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link is invalid or has expired. Request a new one.");
        User u = t.getUser();
        if (u.getStatus() != AccountStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This account is disabled.");
        u.setPasswordHash(passwordEncoder.encode(newPassword));
        tokens.invalidateAll(u.getId(), LocalDateTime.now());
        refreshTokens.revokeAllForUser(u.getId());
        mail.send(u.getEmail(), "password-changed", new EmailTemplates.Content("Your password was changed",
                List.of("Hi " + firstName(u) + ",", "The password for your " + settings.get().siteName() + " account was just changed."),
                "Sign in", settings.get().link("/login"),
                "If this wasn't you, reset your password straight away and contact " +
                        (settings.get().supportEmail() != null ? settings.get().supportEmail() : "the site administrator") + "."));
    }

    // ---------- helpers ----------

    private String issue(User user, PasswordResetToken.Purpose purpose, LocalDateTime expires, String ip) {
        tokens.invalidateAll(user.getId(), LocalDateTime.now());
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        PasswordResetToken t = new PasswordResetToken();
        t.setUser(user);
        t.setTokenHash(hash(token));
        t.setPurpose(purpose);
        t.setExpiresAt(expires);
        t.setRequestedIp(ip == null ? null : ip.substring(0, Math.min(64, ip.length())));
        tokens.save(t);
        return settings.get().link("/reset-password?token=" + token);
    }

    private PasswordResetToken find(String token) {
        if (token == null || token.isBlank() || token.length() > 100) return null;
        return tokens.findByTokenHash(hash(token.trim()))
                .filter(t -> t.getUsedAt() == null && t.getExpiresAt().isAfter(LocalDateTime.now()))
                .orElse(null);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String firstName(User u) {
        String n = u.getFullName() == null ? "" : u.getFullName().trim();
        return n.isEmpty() ? "there" : n.split("\\s+")[0];
    }

    /** t****@gmail.com */
    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 1) return email;
        return email.charAt(0) + "****" + email.substring(at);
    }
}
