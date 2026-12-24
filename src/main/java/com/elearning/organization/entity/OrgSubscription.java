package com.elearning.organization.entity;

import com.elearning.category.entity.Category;
import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Catalog access for up to {@code seats} members between startsAt and endsAt.
 * {@code category} null = every course; otherwise only that category.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "organization_subscriptions")
public class OrgSubscription extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(nullable = false)
    private int seats;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BillingPeriod period;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionStatus status = SubscriptionStatus.PENDING;

    @Column(name = "starts_at")
    private LocalDateTime startsAt;

    @Column(name = "ends_at")
    private LocalDateTime endsAt;

    /** Set once the instructor share of this subscription has been paid into earnings. */
    @Column(name = "distributed_at")
    private LocalDateTime distributedAt;

    public boolean isActiveAt(LocalDateTime now) {
        return status == SubscriptionStatus.ACTIVE && startsAt != null && endsAt != null
                && !now.isBefore(startsAt) && now.isBefore(endsAt);
    }
}
