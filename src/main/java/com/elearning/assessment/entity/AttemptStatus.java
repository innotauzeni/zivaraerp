package com.elearning.assessment.entity;

public enum AttemptStatus {
    IN_PROGRESS,
    SUBMITTED,
    /** Submitted after the time limit (scored 0). */
    EXPIRED
}
