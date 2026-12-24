package com.elearning.integration.core;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dot paths for mapping: {@code document.instructor.fullName}, {@code items[0].title}, {@code data.users}.
 * Read returns null for missing paths; write creates objects/arrays on the way.
 */
public final class JsonPaths {
    private static final Pattern SEGMENT = Pattern.compile("([^.\\[\\]]+)|\\[(\\d+)]");
    private static final Pattern TEMPLATE = Pattern.compile("\\{\\{\\s*([^}]+?)\\s*}}");
    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private JsonPaths() {
    }

    private record Seg(String field, Integer index) {
    }

    private static List<Seg> parse(String path) {
        List<Seg> out = new ArrayList<>();
        if (path == null) return out;
        Matcher m = SEGMENT.matcher(path.trim());
        while (m.find()) out.add(m.group(1) != null ? new Seg(m.group(1), null) : new Seg(null, Integer.parseInt(m.group(2))));
        return out;
    }

    public static JsonNode read(JsonNode root, String path) {
        if (root == null) return null;
        if (path == null || path.isBlank() || path.equals("$")) return root;
        JsonNode cur = root;
        for (Seg s : parse(path)) {
            if (cur == null || cur.isNull() || cur.isMissingNode()) return null;
            cur = s.field != null ? cur.get(s.field) : (cur.isArray() ? cur.get(s.index) : null);
        }
        return cur == null || cur.isMissingNode() ? null : cur;
    }

    public static String readText(JsonNode root, String path) {
        JsonNode n = read(root, path);
        if (n == null || n.isNull()) return null;
        return n.isValueNode() ? n.asString() : n.toString();
    }

    public static void write(ObjectNode root, String path, JsonNode value) {
        List<Seg> segs = parse(path);
        if (segs.isEmpty() || segs.get(0).field == null) throw new IllegalArgumentException("Target must start with a field name: " + path);
        JsonNode cur = root;
        for (int i = 0; i < segs.size(); i++) {
            Seg s = segs.get(i);
            boolean last = i == segs.size() - 1;
            Seg next = last ? null : segs.get(i + 1);
            if (s.field != null) {
                ObjectNode obj = (ObjectNode) cur;
                if (last) { obj.set(s.field, value); return; }
                JsonNode child = obj.get(s.field);
                if (child == null || child.isNull() || (next.index != null && !child.isArray()) || (next.field != null && !child.isObject())) {
                    child = next.index != null ? F.arrayNode() : F.objectNode();
                    obj.set(s.field, child);
                }
                cur = child;
            } else {
                if (!(cur instanceof ArrayNode arr)) throw new IllegalArgumentException("Not an array at " + path);
                while (arr.size() <= s.index) arr.addNull();
                if (last) { arr.set(s.index, value); return; }
                JsonNode child = arr.get(s.index);
                if (child == null || child.isNull()) {
                    child = next.index != null ? F.arrayNode() : F.objectNode();
                    arr.set(s.index, child);
                }
                cur = child;
            }
        }
    }

    /** Replaces {{path}} placeholders with values read from root (missing → empty). */
    public static String render(String template, JsonNode root) {
        if (template == null) return null;
        Matcher m = TEMPLATE.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String v = readText(root, m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v == null ? "" : v));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Every leaf path in a sample with an example value (arrays are shown by their first element as [0]). */
    public static Map<String, String> flatten(JsonNode root) {
        Map<String, String> out = new LinkedHashMap<>();
        flatten(root, "", out, 0);
        return out;
    }

    private static void flatten(JsonNode n, String prefix, Map<String, String> out, int depth) {
        if (n == null || depth > 8 || out.size() > 400) return;
        if (n.isObject()) {
            for (Map.Entry<String, JsonNode> e : n.properties()) {
                flatten(e.getValue(), prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey(), out, depth + 1);
            }
        } else if (n.isArray()) {
            if (!prefix.isEmpty()) out.put(prefix, "[" + n.size() + " item(s)]");
            if (!n.isEmpty()) flatten(n.get(0), prefix + "[0]", out, depth + 1);
        } else if (!prefix.isEmpty()) {
            out.put(prefix, n.isNull() ? "null" : n.asString());
        }
    }

    /** Paths of arrays in a response (candidates for "where are the records?"). */
    public static List<String> arrayPaths(JsonNode root) {
        List<String> out = new ArrayList<>();
        if (root != null && root.isArray()) out.add("$");
        collectArrays(root, "", out, 0);
        return out;
    }

    private static void collectArrays(JsonNode n, String prefix, List<String> out, int depth) {
        if (n == null || depth > 6 || !n.isObject()) return;
        for (Map.Entry<String, JsonNode> e : n.properties()) {
            String p = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue().isArray()) out.add(p);
            else collectArrays(e.getValue(), p, out, depth + 1);
        }
    }
}
