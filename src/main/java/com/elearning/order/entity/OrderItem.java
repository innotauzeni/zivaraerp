package com.elearning.order.entity;

import com.elearning.course.entity.Course;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Title and price are copied at purchase time so the order stays correct if the course changes. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "order_items")
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CourseOrder order;

    /** Null if the course was deleted later. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @Column(name = "course_title", nullable = false, length = 150)
    private String courseTitle;

    /** Seats bought (1 for personal purchases). Prices below are line totals. */
    @Column(nullable = false)
    private int quantity = 1;

    /** Course price before discount. */
    @Column(name = "list_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal listPrice;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;

    /** Amount actually charged for this course (listPrice - discount). */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /** Who earns from this sale (copied from the course at purchase time). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "instructor_id")
    private com.elearning.user.entity.User instructor;
}
