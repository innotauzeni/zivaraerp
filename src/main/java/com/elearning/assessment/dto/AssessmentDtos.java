package com.elearning.assessment.dto;

import com.elearning.assessment.entity.AssessmentType;
import com.elearning.assessment.entity.AttemptStatus;
import com.elearning.assessment.entity.QuestionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.List;

public final class AssessmentDtos {
    private AssessmentDtos() {
    }

    // ---------- instructor requests ----------

    /** lessonId: required for QUIZ (a lesson of type QUIZ in the same course), ignored for EXAM. */
    public record AssessmentRequest(
            @NotNull AssessmentType type,
            @NotBlank @Size(max = 150) String title,
            @Size(max = 2000) String description,
            @Min(1) @Max(600) Integer timeLimitMinutes,
            @Min(0) @Max(100) int passMarkPercent,
            @Min(1) @Max(100) Integer maxAttempts,
            boolean shuffleQuestions,
            boolean showAnswers,
            boolean published,
            Long lessonId
    ) {
    }

    public record OptionRequest(@NotBlank @Size(max = 500) String text, boolean correct) {
    }

    public record QuestionRequest(
            @NotBlank @Size(max = 2000) String text,
            @NotNull QuestionType type,
            @Min(1) @Max(100) int points,
            @Size(max = 2000) String explanation,
            @NotNull @Size(min = 2, max = 8) List<@Valid OptionRequest> options
    ) {
    }

    // ---------- instructor responses ----------

    public record AssessmentSummary(
            Long id, Long courseId, String courseTitle, Long lessonId, AssessmentType type, String title, String description,
            Integer timeLimitMinutes, int passMarkPercent, Integer maxAttempts, boolean shuffleQuestions, boolean showAnswers,
            boolean published, int questionCount, int totalPoints, long learners, Integer averagePercent, Integer passRate
    ) {
    }

    public record OptionView(Long id, String text, Boolean correct) {
    }

    public record QuestionView(Long id, String text, QuestionType type, int points, String explanation, int sortOrder,
                               List<OptionView> options) {
    }

    public record AssessmentDetail(AssessmentSummary assessment, List<QuestionView> questions) {
    }

    public record ResultRow(Long userId, String fullName, String email, int attempts, int bestPercent, int bestScore,
                            int maxPoints, boolean passed, LocalDateTime lastSubmittedAt) {
    }

    public record ImportError(int row, String message) {
    }

    public record ImportResult(int imported, List<ImportError> errors) {
    }

    // ---------- learner ----------

    public record LearnerAssessment(
            Long id, Long courseId, String courseTitle, AssessmentType type, String title, String description,
            Integer timeLimitMinutes, int passMarkPercent, Integer maxAttempts, int questionCount, int totalPoints,
            int attemptsUsed, Integer bestPercent, boolean passed, Long inProgressAttemptId, boolean canStart
    ) {
    }

    /** Questions without correct answers; deadlineAt null = untimed. */
    public record AttemptView(Long attemptId, Long assessmentId, String title, AssessmentType type, LocalDateTime deadlineAt,
                              LocalDateTime serverNow, List<QuestionView> questions) {
    }

    public record AnswerRequest(@NotNull Long questionId, List<Long> optionIds) {
    }

    public record SubmitRequest(@NotNull List<@Valid AnswerRequest> answers) {
    }

    public record ReviewItem(Long questionId, String text, QuestionType type, int points, int pointsAwarded, boolean correct,
                             List<Long> selectedOptionIds, List<Long> correctOptionIds, String explanation,
                             List<OptionView> options) {
    }

    /** review is empty when the assessment hides answers; certificateCode set when this pass earned one. */
    public record AttemptResult(Long attemptId, Long assessmentId, String title, AttemptStatus status, int scorePoints,
                                int maxPoints, int percent, boolean passed, int passMarkPercent, LocalDateTime submittedAt,
                                List<ReviewItem> review, String certificateCode) {
    }
}
