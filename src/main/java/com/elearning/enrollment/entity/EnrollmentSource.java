package com.elearning.enrollment.entity;

/** How the student got access to the course. */
public enum EnrollmentSource {
    /** Self-enrolled in a free course. */
    FREE,
    /** Bought the course (set by the payment module once it exists). */
    PURCHASE,
    /** Given access by an admin. */
    GRANT,
    /** A seat assigned by the learner's organisation. */
    ORGANIZATION,
    /** Through the organisation's catalog subscription (only while it is active). */
    SUBSCRIPTION
}
