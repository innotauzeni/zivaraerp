package com.elearning.integration.connector;

import com.elearning.integration.core.JsonPaths;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns a source JSON (event envelope or a pulled record) into a target JSON using simple rules:
 * "target field ← source field / fixed value / text template", with an optional transform and default.
 */
public final class MappingEngine {
    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private MappingEngine() {
    }

    public enum SourceType { FIELD, CONSTANT, TEMPLATE }

    public enum Transform { NONE, TRIM, UPPER, LOWER, NUMBER, STRING, BOOLEAN, DATE, DATETIME, FIRST_WORD, LAST_WORDS, SAFE_EMAIL }

    /** target: where the value goes (e.g. student.email); source: path, fixed text or template with {{path}}. */
    public record Rule(String target, SourceType sourceType, String source, Transform transform, String defaultValue) {
    }

    public record Result(ObjectNode output, List<String> warnings) {
    }

    public static Result apply(List<Rule> rules, JsonNode source) {
        ObjectNode out = F.objectNode();
        List<String> warnings = new ArrayList<>();
        for (Rule r : rules == null ? List.<Rule>of() : rules) {
            if (r.target() == null || r.target().isBlank()) continue;
            try {
                JsonNode value = switch (r.sourceType() == null ? SourceType.FIELD : r.sourceType()) {
                    case CONSTANT -> r.source() == null ? F.nullNode() : F.stringNode(r.source());
                    case TEMPLATE -> F.stringNode(JsonPaths.render(r.source(), source));
                    case FIELD -> {
                        JsonNode v = JsonPaths.read(source, r.source());
                        yield v == null ? F.nullNode() : v.deepCopy();
                    }
                };
                if ((value.isNull() || (value.isString() && value.asString().isEmpty())) && r.defaultValue() != null && !r.defaultValue().isEmpty()) {
                    // defaults may contain {{fields}}, e.g. {{CustomerId}}@students.school.ac.zw
                    value = F.stringNode(JsonPaths.render(r.defaultValue(), source).trim());
                }
                value = transform(value, r.transform() == null ? Transform.NONE : r.transform());
                JsonPaths.write(out, r.target().trim(), value);
            } catch (RuntimeException e) {
                warnings.add(r.target() + ": " + e.getMessage());
            }
        }
        return new Result(out, warnings);
    }

    static JsonNode transform(JsonNode v, Transform t) {
        if (v == null || v.isNull() || t == Transform.NONE) return v;
        String s = v.isValueNode() ? v.asString() : v.toString();
        return switch (t) {
            case TRIM -> F.stringNode(s.trim());
            case UPPER -> F.stringNode(s.toUpperCase(Locale.ROOT));
            case LOWER -> F.stringNode(s.toLowerCase(Locale.ROOT));
            case STRING -> F.stringNode(s);
            case NUMBER -> {
                String n = s.replaceAll("[^0-9.\\-]", "");
                if (n.isEmpty()) throw new IllegalArgumentException("\"" + s + "\" is not a number");
                yield F.numberNode(new BigDecimal(n));
            }
            case BOOLEAN -> F.booleanNode(switch (s.trim().toLowerCase(Locale.ROOT)) {
                case "true", "yes", "y", "1", "active", "on" -> true;
                default -> false;
            });
            case DATE -> F.stringNode(parseDate(s).toLocalDate().toString());
            case DATETIME -> F.stringNode(parseDate(s).toString());
            case FIRST_WORD -> F.stringNode(s.trim().split("\\s+")[0]);
            case SAFE_EMAIL -> {
                String e = s.trim().toLowerCase(Locale.ROOT);
                int at = e.lastIndexOf('@');
                if (at <= 0) throw new IllegalArgumentException("\"" + s + "\" is not an email");
                String local = e.substring(0, at).replaceAll("[^a-z0-9._+-]", "-").replaceAll("-{2,}", "-").replaceAll("(^[-.]+|[-.]+$)", "");
                String domain = e.substring(at + 1).replaceAll("[^a-z0-9.-]", "");
                if (local.isEmpty() || !domain.contains(".")) throw new IllegalArgumentException("\"" + s + "\" is not an email");
                yield F.stringNode(local + "@" + domain);
            }
            case LAST_WORDS -> {
                String[] parts = s.trim().split("\\s+", 2);
                yield F.stringNode(parts.length > 1 ? parts[1] : "");
            }
            case NONE -> v;
        };
    }

    private static LocalDateTime parseDate(String s) {
        String x = s.trim();
        try { return OffsetDateTime.parse(x).toLocalDateTime(); } catch (Exception ignored) { }
        try { return LocalDateTime.parse(x.replace(' ', 'T')); } catch (Exception ignored) { }
        try { return LocalDate.parse(x).atStartOfDay(); } catch (Exception ignored) { }
        for (String p : new String[]{"dd/MM/yyyy", "d/M/yyyy", "MM/dd/yyyy", "dd-MM-yyyy", "yyyy/MM/dd"}) {
            try { return LocalDate.parse(x, DateTimeFormatter.ofPattern(p)).atStartOfDay(); } catch (Exception ignored) { }
        }
        throw new IllegalArgumentException("\"" + s + "\" is not a date");
    }

    /** Suggests rules by matching target names to source leaf names (email ↔ document.userEmail, etc.). */
    public static List<Rule> autoMap(List<String> targets, List<String> sourcePaths) {
        List<Rule> out = new ArrayList<>();
        for (String t : targets) {
            String tn = norm(last(t));
            String best = null;
            int bestScore = 0;
            for (String p : sourcePaths) {
                String pn = norm(last(p));
                int score = pn.equals(tn) ? 100 : pn.endsWith(tn) || tn.endsWith(pn) ? 70 : pn.contains(tn) || tn.contains(pn) ? 40 : 0;
                if (score > 0 && p.contains("[")) score -= 10;          // prefer non-array fields
                if (score > 0) score -= p.split("\\.").length;          // prefer shallow fields
                if (score > bestScore) { bestScore = score; best = p; }
            }
            if (best != null && bestScore >= 30) out.add(new Rule(t, SourceType.FIELD, best, Transform.NONE, null));
        }
        return out;
    }

    private static String last(String path) {
        String p = path.replaceAll("\\[\\d+]", "");
        int i = p.lastIndexOf('.');
        return i < 0 ? p : p.substring(i + 1);
    }

    private static String norm(String s) {
        String n = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return switch (n) {
            case "mail", "emailaddress", "useremail" -> "email";
            case "name", "displayname", "studentname", "username" -> "fullname";
            case "mobile", "cell", "phonenumber", "msisdn" -> "phone";
            default -> n;
        };
    }
}
