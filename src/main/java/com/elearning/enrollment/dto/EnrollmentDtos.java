package com.elearning.enrollment.dto;

import com.elearning.enrollment.entity.EnrollmentSource;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class EnrollmentDtos {
    private EnrollmentDtos() {
    }

    // ---------- requests ----------

    public record GrantRequest(@NotNull Long userId) {
    }

    /** Both fields optional: send positionSeconds while watching, completed=true when done. */
    public record ProgressRequest(Boolean completed, @Min(0) Integer positionSeconds) {
    }

    // ---------- responses ----------

    public record CourseSummary(Long id, String title, String slug, String thumbnailUrl, String instructorName) {
    }

    public record Progress(int completedLessons, int totalLessons, int percent) {
        public static Progress of(long completed, long total) {
            int pct = total == 0 ? 0 : (int) Math.min(100, completed * 100 / total);
            return new Progress((int) completed, (int) total, pct);
        }
    }

    public record EnrollmentResponse(
            Long id, CourseSummary course, EnrollmentSource source, BigDecimal pricePaid,
            LocalDateTime enrolledAt, LocalDateTime lastAccessedAt, LocalDateTime completedAt,
            Progress progress
    ) {
    }

    /** includedInPlan = name of the organisation whose subscription covers the course (when not enrolled yet). */
    public record EnrollmentStatus(boolean enrolled, EnrollmentResponse enrollment, String includedInPlan) {
    }

    public record LessonProgressResponse(Long lessonId, boolean completed, int positionSeconds,
                                         Progress courseProgress, LocalDateTime courseCompletedAt) {
    }

    public record StudentResponse(
            Long userId, String fullName, String email, EnrollmentSource source,
            LocalDateTime enrolledAt, LocalDateTime lastAccessedAt, LocalDateTime completedAt,
            Progress progress
    ) {
    }
}
