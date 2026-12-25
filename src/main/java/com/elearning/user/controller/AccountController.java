package com.elearning.user.controller;

import com.elearning.user.dto.AccountDtos.*;
import com.elearning.user.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Self-service for the signed-in user. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/account")
public class AccountController {
    private final AccountService accountService;

    @GetMapping("/profile")
    public ProfileResponse profile(Authentication auth) { return accountService.profile(auth.getName()); }

    @PutMapping("/profile")
    public ProfileResponse updateProfile(Authentication auth, @Valid @RequestBody ProfileRequest request) {
        return accountService.updateProfile(auth.getName(), request);
    }

    /** Signs out every device; sign in again with the new password. */
    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(Authentication auth, @Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(auth.getName(), request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProfileResponse uploadAvatar(Authentication auth, @RequestPart("file") MultipartFile file) {
        return accountService.uploadAvatar(auth.getName(), file);
    }

    @DeleteMapping("/avatar")
    public ProfileResponse removeAvatar(Authentication auth) { return accountService.removeAvatar(auth.getName()); }

    @GetMapping("/sessions")
    public List<SessionResponse> sessions(Authentication auth) { return accountService.sessions(auth.getName()); }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> revokeSession(Authentication auth, @PathVariable Long id) {
        accountService.revokeSession(auth.getName(), id);
        return ResponseEntity.noContent().build();
    }

    /** Sign out of every device. */
    @DeleteMapping("/sessions")
    public ResponseEntity<Void> revokeAll(Authentication auth) {
        accountService.revokeAllSessions(accountService.user(auth.getName()).getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/logins")
    public Page<LoginEventResponse> logins(Authentication auth, @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return accountService.logins(accountService.user(auth.getName()).getId(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    public record Preferences(boolean emailNotifications) {
    }

    @GetMapping("/preferences")
    public Preferences preferences(Authentication auth) {
        return new Preferences(accountService.emailNotifications(auth.getName()));
    }

    @PutMapping("/preferences")
    public Preferences updatePreferences(Authentication auth, @RequestBody Preferences p) {
        return new Preferences(accountService.setEmailNotifications(auth.getName(), p.emailNotifications()));
    }
}
