package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PayPal Checkout (Orders v2): create order → buyer approves on PayPal → we capture when the status is checked.
 * Secrets: clientId, clientSecret. Test mode uses the PayPal sandbox.
 * Webhooks only trigger a status check against the PayPal API, so they cannot be forged into a payment.
 */
@Component
@RequiredArgsConstructor
public class PayPalDriver implements GatewayDriver {
    private final GatewayHttp http;
    private final JsonMapper mapper;
    private final Map<String, CachedToken> tokens = new ConcurrentHashMap<>();

    private record CachedToken(String token, long expiresAt) {
    }

    @Override
    public PaymentGateway.Type type() { return PaymentGateway.Type.PAYPAL; }

    private static String base(Ctx ctx) {
        return ctx.gateway().isTestMode() ? "https://api-m.sandbox.paypal.com" : "https://api-m.paypal.com";
    }

    @Override
    public Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail) {
        String token = token(ctx);
        ObjectNode body = mapper.createObjectNode();
        body.put("intent", "CAPTURE");
        ObjectNode unit = body.putArray("purchase_units").addObject();
        unit.put("reference_id", order.getReference());
        unit.put("custom_id", order.getReference());
        unit.put("invoice_id", order.getReference());
        unit.put("description", clip(StripeDriver.title(order, ctx.brand()), 127));
        ObjectNode amount = unit.putObject("amount");
        amount.put("currency_code", order.getCurrency());
        amount.put("value", order.getTotal().setScale(2, RoundingMode.HALF_UP).toPlainString());
        ObjectNode exp = body.putObject("payment_source").putObject("paypal").putObject("experience_context");
        exp.put("return_url", ctx.returnUrlFor(order.getReference()));
        exp.put("cancel_url", ctx.returnUrlFor(order.getReference()) + "&cancelled=1");
        exp.put("user_action", "PAY_NOW");
        exp.put("shipping_preference", "NO_SHIPPING");
        if (ctx.brand() != null) exp.put("brand_name", clip(ctx.brand(), 127));
        Map<String, String> h = bearer(token);
        h.put("PayPal-Request-Id", order.getReference());
        GatewayHttp.Response r = http.json("POST", base(ctx) + "/v2/checkout/orders", h, body);
        if (!r.ok() || r.json() == null) return Initiation.failed(error(r));
        String approve = null;
        for (JsonNode link : r.json().path("links").values()) {
            String rel = link.path("rel").asString("");
            if (rel.equals("payer-action") || rel.equals("approve")) approve = link.path("href").asString(null);
        }
        if (approve == null) return Initiation.failed("PayPal did not return an approval link");
        return new Initiation(OrderStatus.PENDING, approve, null, null, r.json().path("id").asString(null), null);
    }

    @Override
    public PollResult poll(Ctx ctx, CourseOrder order) {
        if (order.getProviderReference() == null) return new PollResult(OrderStatus.PENDING, null, null);
        String token = token(ctx);
        String url = base(ctx) + "/v2/checkout/orders/" + order.getProviderReference();
        GatewayHttp.Response r = http.send("GET", url, bearer(token), null);
        if (!r.ok() || r.json() == null) throw new GatewayException("PayPal status check failed: " + error(r));
        String status = r.json().path("status").asString("");
        JsonNode result = r.json();
        if ("APPROVED".equals(status)) {
            Map<String, String> h = bearer(token);
            h.put("PayPal-Request-Id", order.getReference() + "-capture");
            GatewayHttp.Response cap = http.json("POST", url + "/capture", h, "{}");
            if (cap.json() == null) throw new GatewayException("PayPal capture failed: " + error(cap));
            if (!cap.ok() && !cap.json().toString().contains("ORDER_ALREADY_CAPTURED")) {
                return new PollResult(OrderStatus.FAILED, null, null);
            }
            result = cap.ok() ? cap.json() : http.send("GET", url, bearer(token), null).json();
            status = result.path("status").asString("");
        }
        if ("COMPLETED".equals(status)) {
            JsonNode capture = result.path("purchase_units").path(0).path("payments").path("captures").path(0);
            String captureStatus = capture.path("status").asString("COMPLETED");
            if ("DECLINED".equals(captureStatus) || "FAILED".equals(captureStatus)) return new PollResult(OrderStatus.FAILED, null, null);
            if (!"COMPLETED".equals(captureStatus)) return new PollResult(OrderStatus.PENDING, null, null);
            BigDecimal amount = capture.path("amount").hasNonNull("value") ? new BigDecimal(capture.path("amount").path("value").asString()) : null;
            return new PollResult(OrderStatus.PAID, capture.path("id").asString(order.getProviderReference()), amount);
        }
        if ("VOIDED".equals(status)) return new PollResult(OrderStatus.CANCELLED, null, null);
        return new PollResult(OrderStatus.PENDING, null, null);
    }

    @Override
    public WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body) {
        JsonNode event = mapper.readTree(body);
        String type = event.path("event_type").asString("");
        JsonNode res = event.path("resource");
        if (type.startsWith("CHECKOUT.ORDER.")) {
            return new WebhookOutcome(res.path("purchase_units").path(0).path("reference_id").asString(null), res.path("id").asString(null), null, null, type);
        }
        if (type.startsWith("PAYMENT.CAPTURE.")) {
            return new WebhookOutcome(res.path("custom_id").asString(null),
                    res.path("supplementary_data").path("related_ids").path("order_id").asString(null), null, null, type);
        }
        return WebhookOutcome.ignored("Ignored PayPal event " + type);
    }

    private String token(Ctx ctx) {
        String id = ctx.requireSecret("clientId", "PayPal client ID");
        String secret = ctx.requireSecret("clientSecret", "PayPal client secret");
        String cacheKey = base(ctx) + "|" + id;
        CachedToken c = tokens.get(cacheKey);
        if (c != null && c.expiresAt() > System.currentTimeMillis() + 60_000) return c.token();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Basic " + Base64.getEncoder().encodeToString((id + ":" + secret).getBytes(StandardCharsets.UTF_8)));
        GatewayHttp.Response r = http.form("POST", base(ctx) + "/v1/oauth2/token", h, Map.of("grant_type", "client_credentials"));
        if (!r.ok() || r.json() == null || !r.json().hasNonNull("access_token")) throw new GatewayException("PayPal sign-in failed: " + error(r));
        String token = r.json().path("access_token").asString();
        tokens.put(cacheKey, new CachedToken(token, System.currentTimeMillis() + r.json().path("expires_in").asLong(300) * 1000));
        return token;
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private static String error(GatewayHttp.Response r) {
        JsonNode j = r.json();
        if (j != null) {
            String msg = j.path("message").asString(j.path("error_description").asString(null));
            JsonNode detail = j.path("details").path(0);
            if (detail.hasNonNull("description")) msg = (msg == null ? "" : msg + " — ") + detail.path("description").asString();
            if (msg != null) return "PayPal: " + msg;
        }
        return "PayPal: " + r.describe();
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
