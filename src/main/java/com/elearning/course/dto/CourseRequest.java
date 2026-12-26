package com.elearning.course.dto;

import com.elearning.course.entity.CourseLevel;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record CourseRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 150)
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 5000)
        String description,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.00", message = "Price cannot be negative")
        @Digits(integer = 8, fraction = 2)
        BigDecimal price,

        CourseLevel level,

        @NotNull(message = "Category is required")
        Long categoryId,
        /** ECD to tertiary; optional. */
        com.elearning.course.entity.EducationLevel educationLevel,
        /** ECD_A, ECD_B, GRADE_1 … GRADE_7, FORM_1 … FORM_6, TERTIARY, PROFESSIONAL; optional. */
        String classLevel
) {
}
