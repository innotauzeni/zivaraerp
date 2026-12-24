package com.elearning.organization.dto;

import com.elearning.enrollment.dto.EnrollmentDtos.Progress;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.organization.entity.*;
import com.elearning.payment.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class OrgDtos {
    private OrgDtos() {
    }

    // ---------- requests ----------

    public record OrgRequest(
            @NotBlank @Size(max = 150) String name,
            @NotNull OrgType type,
            @NotBlank @Email @Size(max = 150) String contactEmail
    ) {
    }

    public record InviteRequest(@NotEmpty @Size(max = 200) List<@Email @NotBlank String> emails, OrgRole role) {
    }

    public record RoleRequest(@NotNull OrgRole role) {
    }

    public record AssignRequest(@NotNull Long memberId) {
    }

    public record SeatItem(@NotNull Long courseId, @Min(1) @Max(10000) int quantity) {
    }

    public enum PurchaseKind { SEATS, SUBSCRIPTION }

    /**
     * SEATS: items. SUBSCRIPTION: seats + period (+ optional categoryId; null = whole catalog).
     * method/phone only for checkout (ignored by quote).
     */
    public record OrgPurchaseRequest(
            @NotNull PurchaseKind kind,
            List<@Valid SeatItem> items,
            @Min(1) @Max(100000) Integer seats,
            BillingPeriod period,
            Long categoryId,
            PaymentMethod method,
            /** Required when method = GATEWAY. */
            Long gatewayId,
            @Pattern(regexp = "07\\d{8}", message = "Use a Zimbabwean mobile number like 0771234567") String phone
    ) {
    }

    // ---------- responses ----------

    public record OrgSummary(Long id, String name, String slug, OrgType type, String contactEmail,
                             OrgRole myRole, long members, LocalDateTime createdAt) {
    }

    public record SubscriptionResponse(Long id, Long categoryId, String categoryName, int seats, long seatsUsed,
                                       BillingPeriod period, BigDecimal amount, SubscriptionStatus status,
                                       LocalDateTime startsAt, LocalDateTime endsAt, boolean active,
                                       LocalDateTime distributedAt, String organizationName) {
    }

    public record OrgDetail(OrgSummary organization, long invited, long seatsTotal, long seatsUsed,
                            SubscriptionResponse activeSubscription) {
    }

    public record MemberResponse(Long id, Long userId, String email, String fullName, OrgRole role,
                                 MemberStatus status, LocalDateTime invitedAt, LocalDateTime joinedAt) {
    }

    public record InvitationResponse(Long memberId, Long organizationId, String organizationName, OrgType type,
                                     OrgRole role, LocalDateTime invitedAt) {
    }

    public record Assignee(Long userId, String fullName, String email, LocalDateTime assignedAt) {
    }

    public record LicenseResponse(Long id, Long courseId, String courseTitle, String thumbnailUrl,
                                  int seatsTotal, long seatsUsed, List<Assignee> assignees) {
    }

    public record ProgressRow(Long userId, String fullName, String email, Long courseId, String courseTitle,
                              EnrollmentSource source, LocalDateTime enrolledAt, LocalDateTime lastAccessedAt,
                              LocalDateTime completedAt, Progress progress) {
    }

    public record QuoteLine(Long courseId, String title, int quantity, BigDecimal listPrice, BigDecimal discount,
                            BigDecimal price, int volumePercent) {
    }

    public record OrgQuote(PurchaseKind kind, String description, List<QuoteLine> lines, String currency,
                           BigDecimal subtotal, BigDecimal discount, BigDecimal total) {
    }

    public record DistributionLine(Long instructorId, String instructorName, BigDecimal gross, BigDecimal net) {
    }
}
