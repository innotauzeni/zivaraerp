package com.elearning.course.dto;

import com.elearning.category.dto.CategoryResponse;
import com.elearning.course.entity.CourseLevel;
import com.elearning.course.entity.CourseStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CourseResponse(
        Long id,
        String title,
        String slug,
        String description,
        BigDecimal price,
        CourseLevel level,
        CourseStatus status,
        String thumbnailUrl,
        CategoryResponse category,
        InstructorSummary instructor,
        /** Number of learners with access to the course. */
        long students,
        /** Average stars (1 decimal), null when nobody reviewed yet. */
        Double rating,
        long ratingCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        com.elearning.course.entity.EducationLevel educationLevel,
        String classLevel,
        boolean featured
) {
    public record InstructorSummary(Long id, String fullName) {
    }
}
