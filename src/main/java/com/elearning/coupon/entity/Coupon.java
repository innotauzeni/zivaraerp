package com.elearning.coupon.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Scope: {@code course} set = that course only; {@code instructor} set = that instructor's courses only;
 * both null = site-wide (admin coupons).
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "coupons", uniqueConstraints = {
        @UniqueConstraint(name = "uk_coupons_code", columnNames = "code")})
public class Coupon extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Stored upper-case. */
    @Column(nullable = false, length = 40)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountValue;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "instructor_id")
    private User instructor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    /** Null = unlimited. Counted when an order is paid. */
    @Column(name = "max_redemptions")
    private Integer maxRedemptions;

    @Column(nullable = false)
    private int redemptions;

    @Column(name = "starts_at")
    private LocalDateTime startsAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public boolean appliesTo(Course c) {
        if (course != null && !course.getId().equals(c.getId())) return false;
        return instructor == null || instructor.getId().equals(c.getInstructor().getId());
    }

    /** Null when usable now, otherwise the reason it isn't. */
    public String unusableReason(LocalDateTime now) {
        if (!active) return "Coupon is not active";
        if (startsAt != null && now.isBefore(startsAt)) return "Coupon is not valid yet";
        if (expiresAt != null && now.isAfter(expiresAt)) return "Coupon has expired";
        if (maxRedemptions != null && redemptions >= maxRedemptions) return "Coupon has been fully redeemed";
        return null;
    }
}
