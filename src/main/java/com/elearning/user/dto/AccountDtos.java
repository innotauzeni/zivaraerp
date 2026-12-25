package com.elearning.user.dto;

import com.elearning.auth.entity.LoginEvent;
import com.elearning.auth.entity.RefreshToken;
import com.elearning.enrollment.dto.EnrollmentDtos.EnrollmentResponse;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.user.entity.AccountStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** Profile, password, sessions and login history (self-service and admin). */
public final class AccountDtos {
    private AccountDtos() {
    }

    // ---------- requests ----------

    public record ProfileRequest(
            @NotBlank @Size(max = 100) String fullName,
            @Size(max = 120) String headline,
            @Size(max = 2000) String bio,
            @Size(max = 30) @Pattern(regexp = "^$|^[+0-9 ()-]{6,30}$", message = "Invalid phone number") String phone
    ) {
    }

    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }

    /** password empty = generate a temporary one (returned once). */
    public record AdminCreateUserRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(min = 8, max = 72) String password,
            Set<Long> roleIds,
            /** null/true = email a "set your password" link (only when no password was typed) */ Boolean sendWelcomeEmail
    ) {
    }

    public record AdminUpdateUserRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email @Size(max = 150) String email,
            @Size(max = 120) String headline,
            @Size(max = 30) String phone
    ) {
    }

    /** newPassword empty = generate a temporary one (returned once). */
    public record ResetPasswordRequest(@Size(min = 8, max = 72) String newPassword) {
    }

    // ---------- responses ----------

    public record ProfileResponse(Long id, String fullName, String email, String headline, String bio, String phone,
                                  String avatarUrl, List<String> roles, AccountStatus status,
                                  LocalDateTime createdAt, LocalDateTime lastLoginAt) {
    }

    public record CreatedUserResponse(ProfileResponse user, String temporaryPassword) {
    }

    public record PasswordResetResponse(String temporaryPassword) {
    }

    public record SessionResponse(Long id, LocalDateTime createdAt, LocalDateTime expiresAt, String ipAddress,
                                  String userAgent, String authMethod) {
        public static SessionResponse from(RefreshToken t) {
            return new SessionResponse(t.getId(), t.getCreatedAt(), t.getExpiresAt(), t.getIpAddress(), t.getUserAgent(), t.getAuthMethod());
        }
    }

    public record LoginEventResponse(Long id, String email, boolean success, String reason, String ipAddress,
                                     String userAgent, LocalDateTime createdAt) {
        public static LoginEventResponse from(LoginEvent e) {
            return new LoginEventResponse(e.getId(), e.getEmail(), e.isSuccess(), e.getReason(), e.getIpAddress(),
                    e.getUserAgent(), e.getCreatedAt());
        }
    }

    public record UserStats(int enrollments, int completed, long paidOrders, BigDecimal totalSpent) {
    }

    public record OrgMembership(Long organizationId, String name, String role, String status) {
    }

    /** Everything an admin needs on the user detail page. */
    public record UserDetailResponse(ProfileResponse profile, UserStats stats, List<EnrollmentResponse> enrollments,
                                     List<OrderResponse> orders, List<OrgMembership> organizations,
                                     List<LoginEventResponse> recentLogins, int activeSessions) {
    }
}
