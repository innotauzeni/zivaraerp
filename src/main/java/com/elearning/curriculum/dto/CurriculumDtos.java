package com.elearning.curriculum.dto;

import com.elearning.curriculum.entity.LessonType;
import jakarta.validation.constraints.*;

import java.util.List;

public final class CurriculumDtos {
    private CurriculumDtos() {
    }

    // ---------- requests ----------

    public record SectionRequest(@NotBlank @Size(max = 150) String title) {
    }

    public record LessonRequest(
            @NotBlank @Size(max = 150) String title,
            @NotNull LessonType type,
            @Size(max = 100_000) String content,
            Boolean preview,
            @Min(0) Integer durationSeconds
    ) {
    }

    /** Full ordered list of ids; must contain exactly the current children. */
    public record ReorderRequest(@NotEmpty List<Long> ids) {
    }

    public record VideoUploadRequest(@NotBlank String contentType) {
    }

    public record VideoConfirmRequest(@NotBlank String key, @Min(0) Integer durationSeconds) {
    }

    // ---------- responses ----------

    /**
     * {@code unlocked} = the caller may play/read it (course manager, enrolled student, or free preview).
     * {@code videoUrl}/{@code content} are null when locked.
     * {@code completed}/{@code positionSeconds} are the caller's progress; null when not enrolled.
     */
    public record LessonResponse(
            Long id, Long sectionId, String title, LessonType type, boolean preview,
            int durationSeconds, int sortOrder, boolean hasVideo, boolean unlocked,
            String videoUrl, String content,
            Boolean completed, Integer positionSeconds,
            /** Downloadable files (only when unlocked). */
            List<com.elearning.resource.service.ResourceService.ResourceView> resources,
            /** For QUIZ lessons: the quiz to open. */
            Long assessmentId,
            /** WebVTT subtitles for the video (only when unlocked). */
            String captionsUrl
    ) {
    }

    public record SectionResponse(Long id, String title, int sortOrder, int lessonCount,
                                  int durationSeconds, List<LessonResponse> lessons) {
    }

    /** {@code completedLessons}/{@code progressPercent} are null when the caller is not enrolled. */
    public record CurriculumResponse(Long courseId, boolean enrolled, int sectionCount, int lessonCount,
                                     int durationSeconds, Integer completedLessons, Integer progressPercent,
                                     List<SectionResponse> sections) {
    }
}
