package com.elearning.earnings.entity;

public enum EarningStatus {
    /** Owed to the instructor, included in the next payout. */
    AVAILABLE,
    PAID_OUT,
    /** Refunded before being paid out. */
    REVERSED
}
