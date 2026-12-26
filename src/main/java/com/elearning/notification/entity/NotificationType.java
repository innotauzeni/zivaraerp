package com.elearning.notification.entity;

public enum NotificationType {
    ENROLLMENT,
    /** A new assignment was published in a course. */
    ASSIGNMENT,
    /** A learner handed in an assignment (to the teacher). */
    SUBMISSION,
    /** An assignment was marked (to the learner and their parents). */
    GRADE,
    REVIEW,
    REVIEW_REPLY,
    CERTIFICATE,
    INVITATION,
    ANNOUNCEMENT,
    QUESTION,
    ANSWER,
    ORDER,
    PAYOUT,
    SYSTEM
}
