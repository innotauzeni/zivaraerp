package com.elearning.common.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

public final class SlugUtils {
    private SlugUtils() {
    }

    public static String slugify(String input) {
        String s = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        return s.isEmpty() ? "item" : s;
    }

    /** Slugifies and appends -2, -3 ... until {@code exists} returns false. */
    public static String unique(String input, int maxLength, Predicate<String> exists) {
        String base = slugify(input);
        if (base.length() > maxLength - 6) {
            base = base.substring(0, maxLength - 6).replaceAll("-$", "");
        }
        String candidate = base;
        int n = 2;
        while (exists.test(candidate)) {
            candidate = base + "-" + n++;
        }
        return candidate;
    }
}
