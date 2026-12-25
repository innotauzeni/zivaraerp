package com.elearning.payment.gateway;

import com.elearning.integration.core.JsonPaths;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Any HTTP payment gateway, configured without code. The recipe (gateway config JSON) has:
 * <pre>
 * token    (optional) request that returns an access token → {{token}}
 * initiate request that starts the payment
 * response where to find the redirect link / gateway reference / instructions / error in the reply
 * poll     (optional) request that returns the payment status
 * status   where the status and amount are, and which values mean paid / failed / cancelled
 * webhook  where the order reference is, and how the signature is checked
 * </pre>
 * Templates use {{placeholders}}: order.reference, order.amount, order.amountMinor, order.currency, order.description,
 * buyer.email, buyer.name, buyer.phone, buyer.phoneIntl, buyer.phoneE164, urls.return, urls.cancel, urls.webhook,
 * secret.NAME, token, providerReference, brand, now.iso, now.epoch, uuid.
 */
@Component
@RequiredArgsConstructor
public class CustomHttpDriver implements GatewayDriver {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([^}]+?)\\s*}}");

    private final GatewayHttp http;
    private final JsonMapper mapper;
    private final Map<String, CachedToken> tokens = new ConcurrentHashMap<>();

    private record CachedToken(String token, long expiresAt) {
    }

    @Override
    public PaymentGateway.Type type() { return PaymentGateway.Type.CUSTOM; }

    // ---------------------------------------------------------------- initiate

    @Override
    public Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail) {
        JsonNode cfg = ctx.config();
        ObjectNode vars = vars(ctx, order, phone, payerEmail, null);
        if (cfg.path("token").isObject() && !cfg.path("token").path("url").asString("").isBlank()) vars.put("token", token(ctx, vars));
        GatewayHttp.Response r = call(cfg.path("initiate"), vars, "Start payment");
        JsonNode res = cfg.path("response");
        JsonNode reply = reply(r);
        if (!r.ok()) return Initiation.failed(errorFrom(reply, res, r, ctx));
        String successPath = text(res, "successPath");
        if (successPath != null && !matches(JsonPaths.readText(reply, successPath), text(res, "successValues"))) {
            return Initiation.failed(errorFrom(reply, res, r, ctx));
        }
        String redirect = read(reply, text(res, "redirectUrlPath"));
        String providerRef = read(reply, text(res, "providerReferencePath"));
        String instructions = read(reply, text(res, "instructionsPath"));
        if (instructions == null && text(cfg, "instructions") != null) instructions = render(text(cfg, "instructions"), vars, false);
        String statusPath = text(res, "statusPath");
        if (statusPath != null) {
            OrderStatus s = mapStatus(JsonPaths.readText(reply, statusPath), cfg.path("status"));
            if (s == OrderStatus.FAILED || s == OrderStatus.CANCELLED) return Initiation.failed(errorFrom(reply, res, r, ctx));
            if (s == OrderStatus.PAID) return new Initiation(OrderStatus.PAID, null, instructions, null, providerRef, null);
        }
        if (redirect == null && instructions == null) instructions = "Complete the payment with " + ctx.gateway().getName() + ".";
        return new Initiation(OrderStatus.PENDING, redirect, instructions, null, providerRef, null);
    }

    // ---------------------------------------------------------------- poll

    @Override
    public PollResult poll(Ctx ctx, CourseOrder order) {
        JsonNode cfg = ctx.config();
        JsonNode poll = cfg.path("poll");
        if (!poll.isObject() || poll.path("url").asString("").isBlank()) {
            return new PollResult(OrderStatus.PENDING, null, null); // status arrives by webhook only
        }
        ObjectNode vars = vars(ctx, order, order.getPhone(), order.getUser() == null ? null : order.getUser().getEmail(), order.getProviderReference());
        if (cfg.path("token").isObject() && !cfg.path("token").path("url").asString("").isBlank()) vars.put("token", token(ctx, vars));
        GatewayHttp.Response r = call(poll, vars, "Check status");
        JsonNode reply = reply(r);
        if (!r.ok()) throw new GatewayException(ctx.gateway().getName() + " status check failed: " + r.describe());
        JsonNode st = cfg.path("status");
        OrderStatus status = mapStatus(JsonPaths.readText(reply, text(st, "statusPath")), st);
        return new PollResult(status, read(reply, text(st, "providerReferencePath")), amount(reply, st));
    }

    // ---------------------------------------------------------------- webhook

    @Override
    public WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body) {
        JsonNode wh = ctx.config().path("webhook");
        String mode = text(wh, "signatureMode") == null ? "NONE" : text(wh, "signatureMode").toUpperCase(Locale.ROOT);
        boolean verified = false;
        if (!mode.equals("NONE")) {
            String secretName = text(wh, "signatureSecret") == null ? "webhookSecret" : text(wh, "signatureSecret");
            String secret = ctx.requireSecret(secretName, "Webhook secret (" + secretName + ")");
            String headerName = text(wh, "signatureHeader");
            String given = headerName == null ? null : StripeDriver.header(headers, headerName);
            if (given == null) throw new InvalidSignatureException("Missing signature header " + headerName);
            String prefix = text(wh, "signaturePrefix");
            if (prefix != null && given.startsWith(prefix)) given = given.substring(prefix.length());
            String expected = switch (mode) {
                case "HMAC_SHA256" -> hmac("HmacSHA256", secret, body, text(wh, "signatureEncoding"));
                case "HMAC_SHA512" -> hmac("HmacSHA512", secret, body, text(wh, "signatureEncoding"));
                case "HEADER_EQUALS" -> secret;
                default -> throw new GatewayException("Unknown signature mode " + mode);
            };
            boolean hex = !"BASE64".equalsIgnoreCase(text(wh, "signatureEncoding")) && !mode.equals("HEADER_EQUALS");
            byte[] a = (hex ? expected.toLowerCase(Locale.ROOT) : expected).getBytes(StandardCharsets.UTF_8);
            byte[] b = (hex ? given.trim().toLowerCase(Locale.ROOT) : given.trim()).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(a, b)) throw new InvalidSignatureException("Webhook signature does not match");
            verified = true;
        }
        JsonNode payload = parseBody(body, StripeDriver.header(headers, "Content-Type"));
        String ref = read(payload, text(wh, "referencePath"));
        if (ref == null) return WebhookOutcome.ignored("No reference found at \"" + text(wh, "referencePath") + "\"");
        boolean provider = "PROVIDER".equalsIgnoreCase(text(wh, "referenceKind"));
        OrderStatus status = null;
        BigDecimal amount = null;
        boolean hasPoll = ctx.config().path("poll").isObject() && !ctx.config().path("poll").path("url").asString("").isBlank();
        if (verified && !hasPoll && wh.path("trustStatus").asBoolean(false)) {
            JsonNode st = ctx.config().path("status");
            String path = text(wh, "statusPath") != null ? text(wh, "statusPath") : text(st, "statusPath");
            status = mapStatus(JsonPaths.readText(payload, path), st);
            String amountPath = text(wh, "amountPath") != null ? text(wh, "amountPath") : text(st, "amountPath");
            amount = amount(payload, amountPath, st.path("amountDivisor"));
        }
        return new WebhookOutcome(provider ? null : ref, provider ? ref : null, status, amount, verified ? "verified" : "unsigned");
    }

    // ---------------------------------------------------------------- template engine

    ObjectNode vars(Ctx ctx, CourseOrder order, String phone, String email, String providerRef) {
        ObjectNode v = mapper.createObjectNode();
        ObjectNode o = v.putObject("order");
        o.put("reference", order.getReference());
        o.put("amount", order.getTotal().setScale(2, RoundingMode.HALF_UP).toPlainString());
        o.put("amountMinor", StripeDriver.minor(order.getTotal(), order.getCurrency()));
        o.put("currency", order.getCurrency());
        o.put("description", StripeDriver.title(order, ctx.brand()));
        o.put("kind", order.getKind() == null ? "COURSES" : order.getKind().name());
        ObjectNode b = v.putObject("buyer");
        b.put("email", email == null ? "" : email);
        b.put("name", order.getUser() == null ? "" : order.getUser().getFullName());
        String p = phone == null ? "" : phone.replaceAll("[^0-9+]", "");
        String intl = p.startsWith("+") ? p.substring(1) : p.startsWith("0") && p.length() == 10 ? "263" + p.substring(1) : p;
        b.put("phone", p);
        b.put("phoneIntl", intl);
        b.put("phoneE164", intl.isEmpty() ? "" : "+" + intl);
        ObjectNode u = v.putObject("urls");
        u.put("return", ctx.returnUrlFor(order.getReference()));
        u.put("cancel", ctx.returnUrlFor(order.getReference()) + "&cancelled=1");
        u.put("webhook", ctx.webhookUrl());
        ObjectNode s = v.putObject("secret");
        ctx.secrets().forEach(s::put);
        v.put("providerReference", providerRef == null ? "" : providerRef);
        v.put("brand", ctx.brand() == null ? "" : ctx.brand());
        ObjectNode now = v.putObject("now");
        now.put("iso", Instant.now().toString());
        now.put("epoch", Instant.now().getEpochSecond());
        v.put("uuid", UUID.randomUUID().toString());
        return v;
    }

    /** Replaces {{placeholders}}; jsonEscape escapes values for use inside a JSON string. Unknown placeholders are an error. */
    String render(String template, JsonNode vars, boolean jsonEscape) {
        if (template == null) return null;
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String path = m.group(1);
            JsonNode n = JsonPaths.read(vars, path);
            if (n == null) throw new GatewayException("Unknown placeholder {{" + path + "}}");
            String value = n.isValueNode() ? n.asString() : n.toString();
            if (jsonEscape) value = escape(value);
            m.appendReplacement(sb, Matcher.quoteReplacement(value));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private GatewayHttp.Response call(JsonNode step, JsonNode vars, String label) {
        String method = step.path("method").asString("POST").toUpperCase(Locale.ROOT);
        String url = render(step.path("url").asString(""), vars, false);
        if (!url.matches("(?i)^https?://.+")) throw new GatewayException(label + ": URL must start with http(s)://");
        Map<String, String> headers = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> e : step.path("headers").properties()) headers.put(e.getKey(), render(e.getValue().asString(""), vars, false));
        String type = step.path("bodyType").asString("JSON").toUpperCase(Locale.ROOT);
        String template = step.path("body").asString("");
        if (type.equals("NONE") || template.isBlank() || method.equals("GET")) return http.send(method, url, headers, null);
        String filled = render(template, vars, true);
        JsonNode body;
        try {
            body = mapper.readTree(filled);
        } catch (RuntimeException e) {
            throw new GatewayException(label + ": body is not valid JSON after filling the placeholders (" + e.getMessage().split("\n")[0] + ")");
        }
        if (type.equals("FORM")) {
            Map<String, String> fields = new LinkedHashMap<>();
            flattenForm(body, "", fields);
            return http.form(method, url, headers, fields);
        }
        return http.json(method, url, headers, body.toString());
    }

    private String token(Ctx ctx, JsonNode vars) {
        JsonNode t = ctx.config().path("token");
        int cacheSeconds = t.path("cacheSeconds").asInt(0);
        String key = com.elearning.tenant.TenantContext.code() + "|" + ctx.gateway().getId() + "|" + t.path("url").asString("");
        CachedToken c = tokens.get(key);
        if (cacheSeconds > 0 && c != null && c.expiresAt() > System.currentTimeMillis()) return c.token();
        GatewayHttp.Response r = call(t, vars, "Sign in");
        if (!r.ok()) throw new GatewayException(ctx.gateway().getName() + " sign-in failed: " + r.describe());
        String token = read(reply(r), t.path("tokenPath").asString("access_token"));
        if (token == null) throw new GatewayException(ctx.gateway().getName() + " sign-in: no token at \"" + t.path("tokenPath").asString("access_token") + "\"");
        if (cacheSeconds > 0) tokens.put(key, new CachedToken(token, System.currentTimeMillis() + cacheSeconds * 1000L));
        return token;
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode reply(GatewayHttp.Response r) {
        if (r.json() != null) return r.json();
        return parseBody(r.body(), null);
    }

    /** JSON, or form/query-string style replies (key=value&…) turned into an object. */
    private JsonNode parseBody(String body, String contentType) {
        if (body == null || body.isBlank()) return mapper.createObjectNode();
        String b = body.trim();
        if (b.startsWith("{") || b.startsWith("[")) {
            try { return mapper.readTree(b); } catch (RuntimeException ignored) { }
        }
        ObjectNode o = mapper.createObjectNode();
        if (b.contains("=")) {
            for (String pair : b.split("&")) {
                String[] kv = pair.split("=", 2);
                o.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8), kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
            }
        } else {
            o.put("text", b);
        }
        return o;
    }

    private static void flattenForm(JsonNode n, String prefix, Map<String, String> out) {
        if (n.isObject()) {
            for (Map.Entry<String, JsonNode> e : n.properties()) flattenForm(e.getValue(), prefix.isEmpty() ? e.getKey() : prefix + "[" + e.getKey() + "]", out);
        } else if (n.isArray()) {
            int i = 0;
            for (JsonNode x : n.values()) flattenForm(x, prefix + "[" + i++ + "]", out);
        } else if (!n.isNull()) {
            out.put(prefix, n.asString());
        }
    }

    static OrderStatus mapStatus(String value, JsonNode st) {
        if (value == null) return OrderStatus.PENDING;
        if (matches(value, text(st, "paidValues"))) return OrderStatus.PAID;
        if (matches(value, text(st, "failedValues"))) return OrderStatus.FAILED;
        if (matches(value, text(st, "cancelledValues"))) return OrderStatus.CANCELLED;
        return OrderStatus.PENDING;
    }

    private static boolean matches(String value, String list) {
        if (value == null || list == null) return false;
        for (String v : list.split(",")) if (v.trim().equalsIgnoreCase(value.trim())) return true;
        return false;
    }

    private BigDecimal amount(JsonNode reply, JsonNode st) {
        return amount(reply, text(st, "amountPath"), st.path("amountDivisor"));
    }

    private static BigDecimal amount(JsonNode reply, String path, JsonNode divisorNode) {
        String raw = JsonPaths.readText(reply, path);
        if (raw == null || raw.isBlank()) return null;
        try {
            BigDecimal v = new BigDecimal(raw.replaceAll("[^0-9.\\-]", ""));
            BigDecimal divisor = divisorNode == null || divisorNode.isMissingNode() || divisorNode.isNull() ? BigDecimal.ONE : new BigDecimal(divisorNode.asString("1"));
            return divisor.signum() == 0 ? v : v.divide(divisor, 2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String read(JsonNode n, String path) {
        if (path == null || path.isBlank()) return null;
        String v = JsonPaths.readText(n, path);
        return v == null || v.isBlank() ? null : v;
    }

    private String errorFrom(JsonNode reply, JsonNode res, GatewayHttp.Response r, Ctx ctx) {
        String msg = read(reply, text(res, "errorPath"));
        return ctx.gateway().getName() + ": " + (msg != null ? msg : r.describe());
    }

    static String text(JsonNode n, String field) {
        JsonNode v = n == null ? null : n.get(field);
        if (v == null || v.isNull()) return null;
        String s = v.asString("");
        return s.isBlank() ? null : s;
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> { if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c); }
            }
        }
        return sb.toString();
    }

    private static String hmac(String algo, String secret, String body, String encoding) {
        try {
            Mac mac = Mac.getInstance(algo);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), algo));
            byte[] d = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            return "BASE64".equalsIgnoreCase(encoding) ? Base64.getEncoder().encodeToString(d) : HexFormat.of().formatHex(d);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
