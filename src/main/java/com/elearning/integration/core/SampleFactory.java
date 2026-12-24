package com.elearning.integration.core;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Builds an example document from a DTO record by reflection, so the documented payload structure always
 * matches what is really sent. Values are picked from the field name (email, title, price…).
 */
public final class SampleFactory {
    private static final LocalDateTime WHEN = LocalDateTime.of(2025, 1, 15, 10, 0);

    private SampleFactory() {
    }

    public static Object sample(Class<?> type) {
        return value(type, type, "document", 0);
    }

    private static Object value(Class<?> raw, Type generic, String name, int depth) {
        if (depth > 4) return null;
        String n = name.toLowerCase(Locale.ROOT);
        if (raw == String.class) return text(n);
        if (raw == Long.class || raw == long.class || raw == Integer.class || raw == int.class) return number(n);
        if (raw == Double.class || raw == double.class) return n.contains("rating") || n.contains("average") ? 4.6 : 12.5;
        if (raw == BigDecimal.class) return n.contains("percent") ? new BigDecimal("70") : new BigDecimal("49.99");
        if (raw == Boolean.class || raw == boolean.class) return true;
        if (raw == LocalDateTime.class) return WHEN.toString();
        if (raw == LocalDate.class) return WHEN.toLocalDate().toString();
        if (raw.isEnum()) return raw.getEnumConstants().length > 0 ? ((Enum<?>) raw.getEnumConstants()[0]).name() : null;
        if (Collection.class.isAssignableFrom(raw)) {
            Type item = generic instanceof ParameterizedType p ? p.getActualTypeArguments()[0] : String.class;
            Class<?> itemRaw = item instanceof Class<?> c ? c : (item instanceof ParameterizedType p2 ? (Class<?>) p2.getRawType() : String.class);
            Object v = value(itemRaw, item, singular(name), depth + 1);
            return v == null ? List.of() : List.of(v);
        }
        if (Map.class.isAssignableFrom(raw)) return Map.of("key", "value");
        if (raw.isRecord()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (RecordComponent rc : raw.getRecordComponents()) {
                out.put(rc.getName(), value(rc.getType(), rc.getGenericType(), rc.getName(), depth + 1));
            }
            return out;
        }
        return null;
    }

    private static String singular(String s) {
        return s.endsWith("s") ? s.substring(0, s.length() - 1) : s;
    }

    private static Object number(String n) {
        if (n.endsWith("id")) return n.equals("id") ? 123 : 45;
        if (n.contains("percent")) return 80;
        if (n.contains("seconds")) return 600;
        if (n.contains("minutes")) return 30;
        if (n.contains("count") || n.contains("students") || n.contains("members")) return 12;
        if (n.contains("points") || n.contains("score")) return 8;
        return 1;
    }

    private static String text(String n) {
        if (n.contains("email")) return "learner@example.com";
        if (n.contains("url")) return "https://example.com/file.png";
        if (n.contains("fullname") || n.endsWith("name") && (n.contains("user") || n.contains("author") || n.contains("instructor") || n.contains("learner"))) return "Tendai Moyo";
        if (n.contains("name")) return "Example name";
        if (n.contains("title")) return "ZIMSEC O Level Mathematics";
        if (n.contains("slug")) return "zimsec-o-level-mathematics";
        if (n.contains("reference")) return "EL-20250115-ABC123";
        if (n.contains("code")) return "ABC123XYZ";
        if (n.contains("currency")) return "USD";
        if (n.contains("phone")) return "0771234567";
        if (n.contains("description") || n.contains("body") || n.contains("comment") || n.contains("content") || n.contains("bio")) return "Text…";
        return "string";
    }
}
