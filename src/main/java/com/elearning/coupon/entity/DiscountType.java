package com.elearning.coupon.entity;

public enum DiscountType {
    /** value = 1..100 percent off each eligible course. */
    PERCENT,
    /** value = fixed amount off each eligible course (never below 0). */
    FIXED
}
