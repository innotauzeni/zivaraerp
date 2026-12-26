package com.elearning.order.entity;

public enum OrderKind {
    /** A learner buying courses for themselves. */
    COURSES,
    /** An organisation buying course seats. */
    SEATS,
    /** An organisation buying a catalog subscription. */
    SUBSCRIPTION,
    /** A pack of Zivara Coins. */
    COINS
}
