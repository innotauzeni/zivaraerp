package com.elearning.order.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.payment.PaymentMethod;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A purchase of one or more courses. ("Order" is avoided as a class name because ORDER is a JPQL keyword.) */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_orders_reference", columnNames = "reference")})
public class CourseOrder extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Our reference, sent to Paynow and shown to the buyer. */
    @Column(nullable = false, length = 40)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderKind kind = OrderKind.COURSES;

    /** For COINS orders: the pack bought and how many coins (including bonus) it gives. */
    @Column(name = "coin_pack_id")
    private Long coinPackId;
    @Column(name = "coins")
    private Integer coins;

    /** Bank, cash or mobile-money method chosen for a manually confirmed payment, and what was asked for in that currency. */
    @Column(name = "manual_method_id")
    private Long manualMethodId;
    @Column(name = "pay_currency", length = 3)
    private String payCurrency;
    @Column(name = "pay_amount")
    private java.math.BigDecimal payAmount;

    /** Buyer organisation for SEATS / SUBSCRIPTION orders. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id")
    private com.elearning.organization.entity.Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id")
    private com.elearning.organization.entity.OrgSubscription subscription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    /** Set when method = GATEWAY. Eager: tiny table, and order responses always show the gateway name. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "gateway_id")
    private com.elearning.payment.gateway.PaymentGateway gateway;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "coupon_code", length = 40)
    private String couponCode;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total;

    /** Mobile number for EcoCash/OneMoney/InnBucks. */
    @Column(length = 20)
    private String phone;

    @Column(name = "provider_reference", length = 100)
    private String providerReference;

    @Column(name = "poll_url", length = 500)
    private String pollUrl;

    @Column(name = "redirect_url", length = 500)
    private String redirectUrl;

    @Column(length = 500)
    private String instructions;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<OrderItem> items = new ArrayList<>();
}
