package com.elearning.earnings.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.order.entity.OrderItem;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** The instructor's share of one sold course (gross = price paid, net = gross - platform fee). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "instructor_earnings", uniqueConstraints = {
        @UniqueConstraint(name = "uk_earnings_item_type_instructor", columnNames = {"order_item_id", "type", "instructor_id"})})
public class InstructorEarning extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instructor_id", nullable = false)
    private User instructor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_item_id", nullable = false)
    private OrderItem orderItem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @Column(name = "course_title", nullable = false, length = 150)
    private String courseTitle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EarningType type = EarningType.SALE;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal gross;

    @Column(name = "platform_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal platformFee;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal net;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EarningStatus status = EarningStatus.AVAILABLE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payout_id")
    private Payout payout;
}
