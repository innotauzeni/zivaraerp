package com.elearning.coupon.dto;

import com.elearning.coupon.entity.Coupon;
import com.elearning.coupon.entity.DiscountType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class CouponDtos {
    private CouponDtos() {
    }

    /** courseId null = all of the instructor's courses (instructors) or the whole site (admins). */
    public record CouponRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{3,40}", message = "3-40 letters, digits, - or _") String code,
            @NotNull DiscountType discountType,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal discountValue,
            Long courseId,
            @Min(1) Integer maxRedemptions,
            LocalDateTime startsAt,
            LocalDateTime expiresAt,
            Boolean active
    ) {
    }

    public record CouponResponse(
            Long id, String code, DiscountType discountType, BigDecimal discountValue,
            Long courseId, String courseTitle, Long instructorId, String instructorName, String scope,
            Integer maxRedemptions, int redemptions, LocalDateTime startsAt, LocalDateTime expiresAt,
            boolean active, String status, LocalDateTime createdAt
    ) {
        public static CouponResponse from(Coupon c) {
            String scope = c.getCourse() != null ? "COURSE" : c.getInstructor() != null ? "INSTRUCTOR" : "SITEWIDE";
            String reason = c.unusableReason(LocalDateTime.now());
            return new CouponResponse(c.getId(), c.getCode(), c.getDiscountType(), c.getDiscountValue(),
                    c.getCourse() == null ? null : c.getCourse().getId(),
                    c.getCourse() == null ? null : c.getCourse().getTitle(),
                    c.getInstructor() == null ? null : c.getInstructor().getId(),
                    c.getInstructor() == null ? null : c.getInstructor().getFullName(),
                    scope, c.getMaxRedemptions(), c.getRedemptions(), c.getStartsAt(), c.getExpiresAt(),
                    c.isActive(), reason == null ? "USABLE" : reason, c.getCreatedAt());
        }
    }
}
