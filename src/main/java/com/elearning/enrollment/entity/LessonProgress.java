package com.elearning.enrollment.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.curriculum.entity.Lesson;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "lesson_progress", uniqueConstraints = {
        @UniqueConstraint(name = "uk_lesson_progress", columnNames = {"enrollment_id", "lesson_id"})})
public class LessonProgress extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "enrollment_id", nullable = false)
    private Enrollment enrollment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id", nullable = false)
    private Lesson lesson;

    @Column(nullable = false)
    private boolean completed;

    /** Last playback position, so videos resume where the student stopped. */
    @Column(name = "position_seconds", nullable = false)
    private int positionSeconds;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
