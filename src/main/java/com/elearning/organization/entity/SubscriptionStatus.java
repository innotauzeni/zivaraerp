package com.elearning.organization.entity;

public enum SubscriptionStatus {
    /** Ordered, waiting for payment. */
    PENDING,
    /** Paid; gives access between startsAt and endsAt. */
    ACTIVE,
    CANCELLED
}
