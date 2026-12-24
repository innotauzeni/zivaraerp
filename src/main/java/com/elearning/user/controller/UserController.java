package com.elearning.user.controller;

import com.elearning.common.dto.IdsRequest;
import com.elearning.user.dto.AccountDtos;
import com.elearning.user.dto.UpdateUserStatusRequest;
import com.elearning.user.dto.UserResponse;
import com.elearning.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/users")
public class UserController {
    private final UserService userService;
    private final com.elearning.user.service.UserOverviewService userOverviewService;
    private final com.elearning.user.service.AccountService accountService;
    private final com.elearning.user.service.UserDeletionService deletionService;

    @GetMapping("/me")
    public UserService.MeResponse me(Authentication authentication) {
        return userService.me(authentication.getName());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('users.view')")
    public org.springframework.data.domain.Page<UserResponse> all(@RequestParam(required = false) String q,
                                                                 @RequestParam(required = false) String role,
                                                                 @RequestParam(required = false) com.elearning.user.entity.AccountStatus status,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "20") int size) {
        return userService.search(q, role, status, com.elearning.common.util.Paging.of(page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('users.view')")
    public UserResponse get(@PathVariable Long id) {
        return userService.get(id);
    }

    /** Admin adds a user (a temporary password is generated when none is given). */
    @PostMapping
    @PreAuthorize("hasAuthority('users.manage')")
    public org.springframework.http.ResponseEntity<AccountDtos.CreatedUserResponse> create(@Valid @RequestBody AccountDtos.AdminCreateUserRequest request) {
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.CREATED).body(userService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('users.manage')")
    public AccountDtos.ProfileResponse update(@PathVariable Long id, @Valid @RequestBody AccountDtos.AdminUpdateUserRequest request) {
        return userService.update(id, request);
    }

    /** New password, or a generated temporary one; signs the user out everywhere. */
    @PutMapping("/{id}/password")
    @PreAuthorize("hasAuthority('users.manage')")
    public AccountDtos.PasswordResetResponse resetPassword(@PathVariable Long id, @Valid @RequestBody AccountDtos.ResetPasswordRequest request) {
        return userService.resetPassword(id, request.newPassword());
    }

    @GetMapping("/{id}/details")
    @PreAuthorize("hasAuthority('users.view')")
    public AccountDtos.UserDetailResponse details(@PathVariable Long id) {
        return userOverviewService.details(id);
    }

    @GetMapping("/{id}/logins")
    @PreAuthorize("hasAuthority('users.view')")
    public org.springframework.data.domain.Page<AccountDtos.LoginEventResponse> logins(@PathVariable Long id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return accountService.logins(id, org.springframework.data.domain.PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    /** Sign the user out of every device. */
    @DeleteMapping("/{id}/sessions")
    @PreAuthorize("hasAuthority('users.manage')")
    public org.springframework.http.ResponseEntity<Void> signOutEverywhere(@PathVariable Long id) {
        accountService.revokeAllSessions(id);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    /** Replaces the user's roles with the given role ids. */
    @PutMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('users.manage')")
    public UserResponse assignRoles(@PathVariable Long id, @Valid @RequestBody IdsRequest request,
                                    Authentication authentication) {
        return userService.assignRoles(id, request.ids(), authentication.getName());
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('users.manage')")
    public UserResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateUserStatusRequest request,
                                     Authentication authentication) {
        return userService.updateStatus(id, request.status(), authentication.getName());
    }

    /** Whether the user can be deleted, and what blocks it (courses, orders, earnings…). */
    @GetMapping("/{id}/deletion-check")
    @PreAuthorize("hasAuthority('users.manage')")
    public com.elearning.user.service.UserDeletionService.DeletionCheck deletionCheck(@PathVariable Long id) {
        return deletionService.check(id);
    }

    /** Permanently deletes a user without teaching/financial history (409 otherwise: disable them instead). */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('users.manage')")
    public org.springframework.http.ResponseEntity<Void> delete(@PathVariable Long id, Authentication authentication) {
        deletionService.delete(id, authentication.getName());
        return org.springframework.http.ResponseEntity.noContent().build();
    }
}
