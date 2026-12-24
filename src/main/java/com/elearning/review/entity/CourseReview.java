package com.elearning.review.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One learner's 1-5 star rating and review of a course; the instructor can reply once. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "course_reviews", uniqueConstraints = {
        @UniqueConstraint(name = "uk_course_reviews_user", columnNames = {"course_id", "user_id"})})
public class CourseReview extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private int rating;

    @Column(length = 2000)
    private String comment;

    @Column(length = 2000)
    private String reply;

    @Column(name = "replied_at")
    private LocalDateTime repliedAt;
}
