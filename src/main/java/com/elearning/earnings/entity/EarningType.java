package com.elearning.earnings.entity;

public enum EarningType {
    SALE,
    /** Negative entry when a sale that was already paid out gets refunded. */
    REFUND_ADJUSTMENT,
    /** Instructor's share of an organisation subscription, by content completed. */
    SUBSCRIPTION_SHARE
}
