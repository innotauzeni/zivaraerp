package com.elearning.integration.webhook;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Documents for events whose regular API response lacks context (course, user, organisation). */
public final class WebhookDocuments {
    private WebhookDocuments() {
    }

    /** Sent for *Deleted events: what was removed. */
    public record DeletedDocument(Long id, String name, LocalDateTime deletedAt) {
    }

    public record ReviewDocument(Long id, Long courseId, String courseTitle, Long userId, String userName, String userEmail,
                                 int rating, String comment, String reply, LocalDateTime repliedAt, LocalDateTime createdAt) {
    }

    public record LessonProgressDocument(Long enrollmentId, Long userId, String userEmail, String userName, Long courseId,
                                         String courseTitle, Long lessonId, String lessonTitle, int courseProgressPercent,
                                         LocalDateTime completedAt) {
    }

    public record AttemptDocument(Long attemptId, Long assessmentId, String assessmentTitle, String assessmentType, Long courseId,
                                  String courseTitle, Long userId, String userName, String userEmail, int scorePoints, int maxPoints,
                                  int percent, boolean passed, int passMarkPercent, LocalDateTime submittedAt, String certificateCode) {
    }

    public record AnswerDocument(Long id, Long questionId, String questionTitle, Long courseId, String courseTitle, Long userId,
                                 String userName, boolean byInstructor, String body, LocalDateTime createdAt) {
    }

    public record SeatDocument(Long organizationId, String organizationName, Long licenseId, Long courseId, String courseTitle,
                               Long userId, String userName, String userEmail, LocalDateTime at) {
    }

    public record EnrollmentDocument(Long id, Long userId, String userEmail, String userName, Long courseId, String courseTitle,
                                     String source, BigDecimal pricePaid, Long organizationId, Integer progressPercent,
                                     LocalDateTime enrolledAt, LocalDateTime completedAt) {
    }

    public record PingDocument(String message, LocalDateTime sentAt) {
    }

    public static DeletedDocument deleted(Long id, String name) {
        return new DeletedDocument(id, name, LocalDateTime.now());
    }

    public static EnrollmentDocument enrollment(com.elearning.enrollment.entity.Enrollment e, Integer progressPercent) {
        return new EnrollmentDocument(e.getId(), e.getUser().getId(), e.getUser().getEmail(), e.getUser().getFullName(),
                e.getCourse().getId(), e.getCourse().getTitle(), e.getSource() == null ? null : e.getSource().name(), e.getPricePaid(),
                e.getOrganization() == null ? null : e.getOrganization().getId(), progressPercent, e.getCreatedAt(), e.getCompletedAt());
    }

    public static ReviewDocument review(com.elearning.review.entity.CourseReview r) {
        return new ReviewDocument(r.getId(), r.getCourse().getId(), r.getCourse().getTitle(), r.getUser().getId(), r.getUser().getFullName(),
                r.getUser().getEmail(), r.getRating(), r.getComment(), r.getReply(), r.getRepliedAt(), r.getCreatedAt());
    }
}
