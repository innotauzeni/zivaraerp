package com.elearning.course.entity;

import com.elearning.category.entity.Category;
import com.elearning.common.entity.BaseEntity;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "courses", uniqueConstraints = {
        @UniqueConstraint(name = "uk_courses_slug", columnNames = "slug")})
public class Course extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 180)
    private String slug;

    @Column(nullable = false, length = 5000)
    private String description;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CourseLevel level = CourseLevel.ALL_LEVELS;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @jakarta.persistence.Column(name = "education_level", length = 30)
    private EducationLevel educationLevel;

    /** ECD_A … GRADE_7 … FORM_6 (see ClassLevel). */
    @jakarta.persistence.Column(name = "class_level", length = 20)
    private String classLevel;

    /** Shown first in the catalogue until this time (paid for with coins). */
    @jakarta.persistence.Column(name = "featured_until")
    private java.time.LocalDateTime featuredUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CourseStatus status = CourseStatus.DRAFT;

    /** Storage key of the thumbnail in the configured (local or cloud) storage. */
    @Column(name = "thumbnail_key", length = 255)
    private String thumbnailKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instructor_id", nullable = false)
    private User instructor;
}
