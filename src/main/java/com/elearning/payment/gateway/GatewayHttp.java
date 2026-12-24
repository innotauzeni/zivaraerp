package com.elearning.payment.gateway;

import com.elearning.integration.core.OutboundHttp;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP for gateway drivers. When tracing is on (the admin "Test" button) every call is recorded with secrets
 * in headers masked, so the admin can see exactly what was sent and received.
 */
@Component
@RequiredArgsConstructor
public class GatewayHttp {
    private static final ThreadLocal<List<Call>> TRACE = new ThreadLocal<>();

    private final OutboundHttp http;
    private final JsonMapper mapper;

    public record Call(String method, String url, Map<String, String> headers, String body, int status, String response,
                       long durationMs, String error) {
    }

    public record Response(int status, String body, JsonNode json, String error) {
        public boolean ok() {
            return error == null && status >= 200 && status < 300;
        }

        public String describe() {
            if (error != null) return error;
            String b = body == null ? "" : body.length() > 300 ? body.substring(0, 300) + "…" : body;
            return "HTTP " + status + (b.isBlank() ? "" : ": " + b);
        }
    }

    public static void startTrace() { TRACE.set(new ArrayList<>()); }

    public static List<Call> stopTrace() {
        List<Call> calls = TRACE.get();
        TRACE.remove();
        return calls == null ? List.of() : calls;
    }

    public Response send(String method, String url, Map<String, String> headers, String body) {
        return send(method, url, headers, body, java.time.Duration.ofSeconds(60));
    }

    public static boolean isTracing() { return TRACE.get() != null; }

    public Response send(String method, String url, Map<String, String> headers, String body, java.time.Duration timeout) {
        OutboundHttp.Result r = http.send(method, url, headers, body, timeout);
        JsonNode json = null;
        if (r.body() != null && !r.body().isBlank()) {
            String b = r.body().charAt(0) == '\uFEFF' ? r.body().substring(1) : r.body();
            try { json = mapper.readTree(b); } catch (RuntimeException ignored) { }
        }
        List<Call> trace = TRACE.get();
        if (trace != null) trace.add(new Call(method, url, mask(headers), body, r.status(), OutboundHttp.truncate(r.body()), r.durationMs(), r.error()));
        return new Response(r.status(), r.body(), json, r.error());
    }

    public Response json(String method, String url, Map<String, String> headers, Object body) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.putIfAbsent("Content-Type", "application/json");
        h.putIfAbsent("Accept", "application/json");
        return send(method, url, h, body == null ? null : body instanceof String s ? s : mapper.writeValueAsString(body));
    }

    public Response json(String method, String url, Map<String, String> headers, Object body, java.time.Duration timeout) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.putIfAbsent("Content-Type", "application/json");
        h.putIfAbsent("Accept", "application/json");
        return send(method, url, h, body == null ? null : body instanceof String s ? s : mapper.writeValueAsString(body), timeout);
    }

    public Response form(String method, String url, Map<String, String> headers, Map<String, String> fields) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.put("Content-Type", "application/x-www-form-urlencoded");
        h.putIfAbsent("Accept", "application/json");
        return send(method, url, h, encode(fields));
    }

    public static String encode(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        fields.forEach((k, v) -> {
            if (v == null) return;
            if (!sb.isEmpty()) sb.append('&');
            sb.append(URLEncoder.encode(k, StandardCharsets.UTF_8)).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8));
        });
        return sb.toString();
    }

    private static Map<String, String> mask(Map<String, String> headers) {
        Map<String, String> out = new LinkedHashMap<>();
        if (headers == null) return out;
        headers.forEach((k, v) -> {
            String lk = k.toLowerCase();
            boolean secret = lk.contains("authorization") || lk.contains("key") || lk.contains("secret") || lk.contains("token");
            out.put(k, secret && v != null ? (v.length() > 12 ? v.substring(0, Math.min(10, v.length() - 4)) + "…" + v.substring(v.length() - 4) : "••••") : v);
        });
        return out;
    }
}
