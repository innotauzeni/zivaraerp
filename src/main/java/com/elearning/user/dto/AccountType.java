package com.elearning.user.dto;

/** Roles a person may pick when self-registering. Other roles are assigned by an admin. */
public enum AccountType {
    STUDENT,
    INSTRUCTOR,
    /** Parent or guardian who follows learners (no courses of their own). */
    PARENT
}
