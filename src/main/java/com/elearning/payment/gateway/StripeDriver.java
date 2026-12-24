package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Stripe Checkout (hosted payment page: cards, Apple/Google Pay, and local methods enabled in the Stripe dashboard).
 * Secrets: secretKey (sk_test_… / sk_live_…), webhookSecret (whsec_…, optional but recommended).
 */
@Component
@RequiredArgsConstructor
public class StripeDriver implements GatewayDriver {
    private static final String API = "https://api.stripe.com/v1";
    /** Currencies without minor units (amounts are sent as whole numbers). */
    private static final Set<String> ZERO_DECIMAL = Set.of("BIF", "CLP", "DJF", "GNF", "JPY", "KMF", "KRW", "MGA", "PYG", "RWF",
            "UGX", "VND", "VUV", "XAF", "XOF", "XPF");
    private static final long TOLERANCE_SECONDS = 300;

    private final GatewayHttp http;
    private final JsonMapper mapper;

    @Override
    public PaymentGateway.Type type() { return PaymentGateway.Type.STRIPE; }

    @Override
    public Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail) {
        String key = ctx.requireSecret("secretKey", "Stripe secret key");
        String currency = order.getCurrency().toLowerCase(Locale.ROOT);
        Map<String, String> f = new LinkedHashMap<>();
        f.put("mode", "payment");
        f.put("client_reference_id", order.getReference());
        f.put("success_url", ctx.returnUrlFor(order.getReference()));
        f.put("cancel_url", ctx.returnUrlFor(order.getReference()) + "&cancelled=1");
        if (payerEmail != null) f.put("customer_email", payerEmail);
        f.put("metadata[reference]", order.getReference());
        f.put("payment_intent_data[metadata][reference]", order.getReference());
        f.put("line_items[0][quantity]", "1");
        f.put("line_items[0][price_data][currency]", currency);
        f.put("line_items[0][price_data][unit_amount]", String.valueOf(minor(order.getTotal(), order.getCurrency())));
        f.put("line_items[0][price_data][product_data][name]", clip(title(order, ctx.brand()), 250));
        Map<String, String> headers = auth(key);
        headers.put("Idempotency-Key", "checkout-" + order.getReference());   // a retry never creates a second session
        GatewayHttp.Response r = http.form("POST", API + "/checkout/sessions", headers, f);
        if (!r.ok() || r.json() == null) return Initiation.failed(error(r));
        return new Initiation(OrderStatus.PENDING, r.json().path("url").asString(null), null, null,
                r.json().path("id").asString(null), null);
    }

    @Override
    public PollResult poll(Ctx ctx, CourseOrder order) {
        String key = ctx.requireSecret("secretKey", "Stripe secret key");
        if (order.getProviderReference() == null) return new PollResult(OrderStatus.PENDING, null, null);
        GatewayHttp.Response r = http.send("GET", API + "/checkout/sessions/" + order.getProviderReference(), auth(key), null);
        if (!r.ok() || r.json() == null) throw new GatewayException("Stripe status check failed: " + error(r));
        JsonNode s = r.json();
        String paymentStatus = s.path("payment_status").asString("");
        String status = s.path("status").asString("");
        BigDecimal amount = s.hasNonNull("amount_total") ? major(s.path("amount_total").asLong(), s.path("currency").asString(order.getCurrency())) : null;
        if ("paid".equals(paymentStatus) || "no_payment_required".equals(paymentStatus)) {
            String pi = s.path("payment_intent").isString() ? s.path("payment_intent").asString() : s.path("id").asString();
            return new PollResult(OrderStatus.PAID, pi, amount);
        }
        if ("expired".equals(status)) return new PollResult(OrderStatus.CANCELLED, null, null);
        return new PollResult(OrderStatus.PENDING, null, null);
    }

    @Override
    public WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body) {
        String secret = ctx.secret("webhookSecret");
        if (secret != null && !secret.isBlank()) verify(header(headers, "Stripe-Signature"), body, secret);
        JsonNode event = mapper.readTree(body);
        String type = event.path("type").asString("");
        JsonNode obj = event.path("data").path("object");
        if (type.startsWith("checkout.session.")) {
            return new WebhookOutcome(obj.path("client_reference_id").asString(null), obj.path("id").asString(null), null, null, type);
        }
        if (type.startsWith("payment_intent.")) {
            return new WebhookOutcome(obj.path("metadata").path("reference").asString(null), null, null, null, type);
        }
        return WebhookOutcome.ignored("Ignored Stripe event " + type);
    }

    /** Stripe-Signature: t=timestamp,v1=hex(HMAC_SHA256(secret, t + "." + body)). */
    static void verify(String sigHeader, String body, String secret) {
        if (sigHeader == null) throw new InvalidSignatureException("Missing Stripe-Signature header");
        String t = null;
        List<String> v1 = new ArrayList<>();
        for (String part : sigHeader.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) t = kv[1];
            if (kv[0].equals("v1")) v1.add(kv[1]);
        }
        if (t == null || v1.isEmpty()) throw new InvalidSignatureException("Malformed Stripe-Signature header");
        long age = Math.abs(System.currentTimeMillis() / 1000 - Long.parseLong(t));
        if (age > TOLERANCE_SECONDS) throw new InvalidSignatureException("Stripe webhook timestamp too old");
        byte[] expected = hmac(secret, t + "." + body).getBytes(StandardCharsets.UTF_8);
        for (String sig : v1) {
            if (MessageDigest.isEqual(expected, sig.getBytes(StandardCharsets.UTF_8))) return;
        }
        throw new InvalidSignatureException("Stripe signature does not match");
    }

    static String hmac(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static long minor(BigDecimal amount, String currency) {
        return ZERO_DECIMAL.contains(currency.toUpperCase(Locale.ROOT)) ? amount.setScale(0, RoundingMode.HALF_UP).longValueExact()
                : amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    static BigDecimal major(long minor, String currency) {
        return ZERO_DECIMAL.contains(currency.toUpperCase(Locale.ROOT)) ? BigDecimal.valueOf(minor) : BigDecimal.valueOf(minor, 2);
    }

    private static Map<String, String> auth(String key) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + key);
        return h;
    }

    private static String error(GatewayHttp.Response r) {
        if (r.json() != null && r.json().path("error").hasNonNull("message")) return "Stripe: " + r.json().path("error").path("message").asString();
        return "Stripe: " + r.describe();
    }

    static String title(CourseOrder order, String brand) {
        String titles = order.getItems().stream().map(OrderItem::getCourseTitle).filter(Objects::nonNull).collect(Collectors.joining(", "));
        return (brand == null ? "" : brand + ": ") + (titles.isBlank() ? "Order " + order.getReference() : titles);
    }

    static String header(Map<String, String> headers, String name) {
        for (Map.Entry<String, String> e : headers.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        return null;
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
