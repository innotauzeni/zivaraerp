package com.elearning.user.service;

import com.elearning.auth.repository.LoginEventRepository;
import com.elearning.auth.repository.RefreshTokenRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.rbac.entity.Role;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.dto.AccountDtos.*;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/** The signed-in user's own account: profile, photo, password, devices and sign-in history. */
@Service
@RequiredArgsConstructor
public class AccountService {
    private static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginEventRepository loginEventRepository;
    private final PasswordEncoder passwordEncoder;
    private final StorageService storageService;

    @Transactional(readOnly = true)
    public ProfileResponse profile(String email) {
        return toProfile(user(email));
    }

    @Transactional
    public ProfileResponse updateProfile(String email, ProfileRequest r) {
        User u = user(email);
        u.setFullName(r.fullName().trim());
        u.setHeadline(blankToNull(r.headline()));
        u.setBio(blankToNull(r.bio()));
        u.setPhone(blankToNull(r.phone()));
        return toProfile(u);
    }

    /** Signs out every device; the client signs in again with the new password. */
    @Transactional
    public void changePassword(String email, ChangePasswordRequest r) {
        User u = user(email);
        if (!passwordEncoder.matches(r.currentPassword(), u.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        if (r.currentPassword().equals(r.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a password you haven't used just now");
        }
        u.setPasswordHash(passwordEncoder.encode(r.newPassword()));
        refreshTokenRepository.revokeAllForUser(u.getId());
    }

    @Transactional
    public ProfileResponse uploadAvatar(String email, MultipartFile file) {
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Photo must be 2MB or smaller");
        }
        User u = user(email);
        String old = u.getAvatarKey();
        u.setAvatarKey(storageService.store("avatars", file, FileKind.IMAGE));
        TransactionUtils.afterCommit(() -> storageService.delete(old));
        return toProfile(u);
    }

    @Transactional
    public ProfileResponse removeAvatar(String email) {
        User u = user(email);
        String old = u.getAvatarKey();
        u.setAvatarKey(null);
        TransactionUtils.afterCommit(() -> storageService.delete(old));
        return toProfile(u);
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> sessions(String email) {
        return sessionsOf(user(email).getId());
    }

    @Transactional
    public void revokeSession(String email, Long sessionId) {
        refreshTokenRepository.findByIdAndUserId(sessionId, user(email).getId())
                .orElseThrow(() -> new ResourceNotFoundException("Session not found"))
                .setRevoked(true);
    }

    @Transactional
    public void revokeAllSessions(Long userId) {
        refreshTokenRepository.revokeAllForUser(userId);
    }

    @Transactional(readOnly = true)
    public Page<LoginEventResponse> logins(Long userId, Pageable pageable) {
        return loginEventRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable).map(LoginEventResponse::from);
    }

    // ---------- shared helpers ----------

    public List<SessionResponse> sessionsOf(Long userId) {
        return refreshTokenRepository.findActive(userId, LocalDateTime.now()).stream().map(SessionResponse::from).toList();
    }

    public ProfileResponse toProfile(User u) {
        return new ProfileResponse(u.getId(), u.getFullName(), u.getEmail(), u.getHeadline(), u.getBio(), u.getPhone(),
                avatarUrl(u), u.getRoles().stream().map(Role::getName).sorted().toList(), u.getStatus(),
                u.getCreatedAt(), u.getLastLoginAt());
    }

    public String avatarUrl(User u) {
        return storageService.publicUrl(u.getAvatarKey());
    }

    public User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Transactional(readOnly = true)
    public boolean emailNotifications(String email) {
        return userRepository.findByEmail(email).map(com.elearning.user.entity.User::isEmailNotifications).orElse(true);
    }

    @Transactional
    public boolean setEmailNotifications(String email, boolean enabled) {
        com.elearning.user.entity.User u = userRepository.findByEmail(email)
                .orElseThrow(() -> new com.elearning.common.exception.ResourceNotFoundException("User not found"));
        u.setEmailNotifications(enabled);
        return enabled;
    }
}
