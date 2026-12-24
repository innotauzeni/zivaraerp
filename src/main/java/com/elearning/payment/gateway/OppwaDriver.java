package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * OPPWA / ACI "COPYandPAY": create a checkout, show OPPWA's hosted widget (ZimSwitch is usually the PRIVATE_LABEL brand;
 * VISA and MASTER can be added), then verify the payment result server-side.
 * Secrets: accessToken (Bearer), entityId, webhookKey (optional, for encrypted webhooks).
 * Test mode uses eu-test.oppwa.com, live uses eu-prod.oppwa.com.
 */
@Component
@RequiredArgsConstructor
public class OppwaDriver implements GatewayDriver {
    // Result-code groups from the OPPWA documentation
    private static final Pattern SUCCESS = Pattern.compile("^(000\\.000\\.|000\\.100\\.1|000\\.[36]|000\\.400\\.1[12]0)");
    private static final Pattern REVIEW = Pattern.compile("^(000\\.400\\.0[^3]|000\\.400\\.100)");
    private static final Pattern PENDING = Pattern.compile("^(000\\.200|800\\.400\\.5|100\\.400\\.500)");
    private static final Pattern NOT_PAID_YET = Pattern.compile("^(200\\.300\\.404)");   // no payment for this checkout yet
    private static final Pattern CANCELLED = Pattern.compile("^(100\\.396\\.10[1-4])");
    private static final long MIN_POLL_GAP_MS = 15_000;

    private final GatewayHttp http;
    private final JsonMapper mapper;
    private final Map<String, Long> lastPoll = new ConcurrentHashMap<>();

    @Override
    public PaymentGateway.Type type() { return PaymentGateway.Type.OPPWA; }

    static String base(Ctx ctx) {
        String custom = ctx.config().path("baseUrl").asString("");
        if (!custom.isBlank()) return custom.replaceAll("/+$", "");
        return ctx.gateway().isTestMode() ? "https://eu-test.oppwa.com" : "https://eu-prod.oppwa.com";
    }

    @Override
    public Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail) {
        String token = ctx.requireSecret("accessToken", "OPPWA access token");
        String entityId = ctx.requireSecret("entityId", "OPPWA entity ID");
        Map<String, String> f = new LinkedHashMap<>();
        f.put("entityId", entityId);
        f.put("amount", order.getTotal().setScale(2, RoundingMode.HALF_UP).toPlainString());
        f.put("currency", order.getCurrency());
        f.put("paymentType", ctx.config().path("paymentType").asString("DB"));
        f.put("merchantTransactionId", order.getReference());
        f.put("integrity", "true");
        if (payerEmail != null && !payerEmail.isBlank()) f.put("customer.email", payerEmail);
        GatewayHttp.Response r = http.form("POST", base(ctx) + "/v1/checkouts", bearer(token), f);
        JsonNode j = r.json();
        String id = j == null ? null : j.path("id").asString(null);
        if (!r.ok() || id == null) {
            String msg = j == null ? r.describe() : j.path("result").path("description").asString(r.describe());
            return Initiation.failed("Card payment could not start: " + msg);
        }
        String page = ctx.webhookUrl().replaceAll("/webhook$", "/pay")
                + "?checkoutId=" + enc(id) + "&reference=" + enc(order.getReference())
                + (j.hasNonNull("integrity") ? "&integrity=" + enc(j.path("integrity").asString()) : "");
        return new Initiation(OrderStatus.PENDING, page, null, null, id, null);
    }

    @Override
    public PollResult poll(Ctx ctx, CourseOrder order) {
        String checkoutId = order.getProviderReference();
        if (checkoutId == null) return new PollResult(OrderStatus.PENDING, null, null);
        // the order page refreshes every few seconds; OPPWA limits status requests per checkout
        long now = System.currentTimeMillis();
        Long last = lastPoll.get(checkoutId);
        if (last != null && now - last < MIN_POLL_GAP_MS) return new PollResult(OrderStatus.PENDING, null, null);
        lastPoll.put(checkoutId, now);
        if (lastPoll.size() > 5000) lastPoll.clear();
        String token = ctx.requireSecret("accessToken", "OPPWA access token");
        String entityId = ctx.requireSecret("entityId", "OPPWA entity ID");
        GatewayHttp.Response r = http.send("GET", base(ctx) + "/v1/checkouts/" + enc(checkoutId) + "/payment?entityId=" + enc(entityId), bearer(token), null);
        JsonNode j = r.json();
        if (j == null) throw new GatewayException("OPPWA status check failed: " + r.describe());
        String code = j.path("result").path("code").asString("");
        BigDecimal amount = j.hasNonNull("amount") ? new BigDecimal(j.path("amount").asString()) : null;
        return new PollResult(map(code), j.path("id").asString(null), amount);
    }

    static OrderStatus map(String code) {
        if (SUCCESS.matcher(code).find()) return OrderStatus.PAID;
        if (REVIEW.matcher(code).find() || PENDING.matcher(code).find() || NOT_PAID_YET.matcher(code).find() || code.isEmpty()) return OrderStatus.PENDING;
        if (CANCELLED.matcher(code).find()) return OrderStatus.CANCELLED;
        return OrderStatus.FAILED;
    }

    /**
     * OPPWA webhooks are AES-256-GCM encrypted: body = hex ciphertext, headers X-Initialization-Vector and
     * X-Authentication-Tag (hex), key = the webhook secret (hex). A successful decrypt proves the sender.
     */
    @Override
    public WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body) {
        String key = ctx.secret("webhookKey");
        if (key == null || key.isBlank()) return WebhookOutcome.ignored("No webhookKey configured; payments are confirmed by status checks");
        String iv = StripeDriver.header(headers, "X-Initialization-Vector");
        String tag = StripeDriver.header(headers, "X-Authentication-Tag");
        if (iv == null || tag == null) throw new InvalidSignatureException("Missing OPPWA encryption headers");
        String json;
        try {
            HexFormat hex = HexFormat.of();
            byte[] cipherText = hex.parseHex(body.trim());
            byte[] authTag = hex.parseHex(tag.trim());
            byte[] input = new byte[cipherText.length + authTag.length];
            System.arraycopy(cipherText, 0, input, 0, cipherText.length);
            System.arraycopy(authTag, 0, input, cipherText.length, authTag.length);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(hex.parseHex(key.trim()), "AES"), new GCMParameterSpec(authTag.length * 8, hex.parseHex(iv.trim())));
            json = new String(c.doFinal(input), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new InvalidSignatureException("OPPWA webhook could not be decrypted");
        }
        JsonNode n = mapper.readTree(json);
        if (!"PAYMENT".equalsIgnoreCase(n.path("type").asString(""))) return WebhookOutcome.ignored("OPPWA event " + n.path("type").asString(""));
        JsonNode p = n.path("payload");
        String code = p.path("result").path("code").asString("");
        BigDecimal amount = p.hasNonNull("amount") ? new BigDecimal(p.path("amount").asString()) : null;
        OrderStatus status = map(code);
        return new WebhookOutcome(p.path("merchantTransactionId").asString(null), p.path("ndc").asString(null),
                status == OrderStatus.PENDING ? null : status, amount, "OPPWA " + code);
    }

    /** The small page that hosts the OPPWA widget; served by the API at /payments/gateways/{code}/pay. */
    public String paymentPage(Ctx ctx, String checkoutId, String reference, String integrity, String amountLabel) {
        if (!checkoutId.matches("[A-Za-z0-9.\\-]{8,64}") || !reference.matches("[A-Za-z0-9\\-]{3,40}")
                || (integrity != null && !integrity.matches("[A-Za-z0-9+/=\\-]{10,200}"))) {
            throw new GatewayException("Invalid payment link");
        }
        String brands = ctx.config().path("brands").asString("PRIVATE_LABEL").replaceAll("[^A-Z_ ]", "");
        String script = base(ctx) + "/v1/paymentWidgets.js?checkoutId=" + checkoutId;
        String back = esc(ctx.returnUrlFor(reference));
        String brand = esc(ctx.brand() == null ? "" : ctx.brand());
        return """
                <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>Pay — %s</title>
                <style>
                  body{margin:0;font-family:Inter,'Segoe UI',Roboto,Arial,sans-serif;background:linear-gradient(135deg,#eef0ff,#f5f3ff 50%%,#e0f2fe);min-height:100vh;display:grid;place-items:center;color:#1e1b4b}
                  .card{background:#fff;border-radius:20px;box-shadow:0 20px 50px -20px rgba(49,46,129,.35);padding:28px;width:min(460px,calc(100vw - 32px))}
                  h1{font-size:1.25rem;margin:0 0 4px} .muted{color:#64748b;font-size:.9rem;margin:0 0 18px}
                  .amount{font-size:1.8rem;font-weight:800;margin:4px 0 18px;background:linear-gradient(90deg,#4f3fe6,#7c3aed,#0284c7);-webkit-background-clip:text;color:transparent}
                  a.back{display:inline-block;margin-top:14px;color:#5b4cf0;font-size:.9rem;text-decoration:none}
                  .secure{font-size:.78rem;color:#64748b;margin-top:10px}
                </style>
                <script>var wpwlOptions = { style: "card", locale: "en", showCVVHint: true };</script>
                <script src="%s"%s crossorigin="anonymous"></script>
                </head><body><div class="card">
                  <h1>%s checkout</h1><p class="muted">Order %s</p>
                  <div class="amount">%s</div>
                  <form action="%s" class="paymentWidgets" data-brands="%s"></form>
                  <div class="secure">🔒 Card details are entered on the secure payment provider's form, not on this site.</div>
                  <a class="back" href="%s&amp;cancelled=1">← Cancel and go back</a>
                </div></body></html>
                """.formatted(brand, esc(script), integrity == null ? "" : " integrity=\"" + esc(integrity) + "\"", brand, esc(reference),
                esc(amountLabel), back, esc(brands), back);
    }

    private static Map<String, String> bearer(String token) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        return h;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
