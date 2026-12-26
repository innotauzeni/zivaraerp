package com.elearning.auth.service;

import com.elearning.auth.dto.AuthResponse;
import com.elearning.auth.dto.LoginRequest;
import com.elearning.auth.entity.RefreshToken;
import com.elearning.auth.repository.RefreshTokenRepository;
import com.elearning.auth.security.JwtService;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenRevoker revoker;
    private final LoginAuditService audit;

    @Value("${app.jwt.refresh-expiration-days:30}")
    private long refreshExpirationDays;

    /** Every attempt is recorded (login history); repeated failures lock the email for a while. */
    @Transactional
    public AuthResponse login(LoginRequest request, String ip, String userAgent) {
        String email = request.email().trim().toLowerCase();
        audit.requireNotLocked(email);
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (org.springframework.security.authentication.DisabledException e) {
            audit.record(email, false, "Account disabled", ip, userAgent);
            throw e;
        } catch (org.springframework.security.core.AuthenticationException e) {
            audit.record(email, false, "Wrong email or password", ip, userAgent);
            throw e;
        }
        audit.record(email, true, null, ip, userAgent);
        User user = userRepository.findByEmail(authentication.getName()).orElseThrow();
        return issue(user, "password", ip, userAgent);
    }

    /** Rotates the refresh token. Presenting an already-revoked token signs out every session of that user. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthResponse refresh(String rawToken, String ip, String userAgent) {
        RefreshToken token = refreshTokenRepository.findByTokenHash(hash(rawToken))
                .orElseThrow(AuthService::invalid);
        User user = token.getUser();
        if (token.isRevoked()) {
            // token reuse: likely stolen, so end all sessions
            revoker.revokeAll(user.getId());
            throw invalid();
        }
        if (token.getExpiresAt().isBefore(LocalDateTime.now()) || user.getStatus() != AccountStatus.ACTIVE) {
            token.setRevoked(true);
            throw invalid();
        }
        token.setRevoked(true);
        return issue(user, token.getAuthMethod(), ip, userAgent);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokenRepository.findByTokenHash(hash(rawToken)).ifPresent(t -> t.setRevoked(true));
    }

    /** Signs a user in without a password (single sign-on from an LMS). */
    public AuthResponse issueFor(User user, String authMethod, String ip, String userAgent) {
        return issue(user, authMethod, ip, userAgent);
    }

    private AuthResponse issue(User user, String authMethod, String ip, String userAgent) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(hash(raw));
        token.setExpiresAt(LocalDateTime.now().plusDays(refreshExpirationDays));
        token.setAuthMethod(authMethod);
        token.setIpAddress(ip);
        token.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(255, userAgent.length())));
        refreshTokenRepository.save(token);

        return new AuthResponse(jwtService.generateToken(user.getEmail()), raw, "Bearer",
                jwtService.getExpirationSeconds());
    }

    private static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token");
    }

    /** Separate bean so revoke-all commits in its own transaction even though the caller then fails. */
    @Service
    @RequiredArgsConstructor
    public static class RefreshTokenRevoker {
        private final RefreshTokenRepository refreshTokenRepository;

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void revokeAll(Long userId) {
            refreshTokenRepository.revokeAllForUser(userId);
        }
    }
}
