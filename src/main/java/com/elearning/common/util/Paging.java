package com.elearning.common.util;

import org.springframework.data.domain.PageRequest;

/** Request-parameter helpers shared by paged endpoints. */
public final class Paging {
    public static final int MAX_SIZE = 100;

    private Paging() {
    }

    /** Clamps page to >= 0 and size to 1..100 (the order comes from each query). */
    public static PageRequest of(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_SIZE));
    }

    /** "  Tanaka " → "%tanaka%" for a case-insensitive LIKE; null when blank. */
    public static String like(String q) {
        if (q == null || q.isBlank()) return null;
        String escaped = q.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
