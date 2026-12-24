package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Map;

/** One kind of gateway (Stripe, PayPal, custom HTTP). Stateless; everything it needs is in {@link Ctx}. */
public interface GatewayDriver {
    PaymentGateway.Type type();

    /** Starts the payment; returns a redirect URL and/or instructions. Never throws for a declined payment. */
    Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail);

    /** Asks the gateway for the payment status (the source of truth). */
    PollResult poll(Ctx ctx, CourseOrder order);

    /** Verifies a webhook and says which order it is about. */
    WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body);

    /**
     * Everything a driver needs about the configured gateway.
     * @param secrets    decrypted API keys (name → value)
     * @param config     non-secret settings / custom recipe
     * @param returnUrl  buyer comes back here; "?reference=REF" is appended by the driver
     * @param webhookUrl this gateway's webhook endpoint
     */
    record Ctx(PaymentGateway gateway, Map<String, String> secrets, JsonNode config, String returnUrl, String webhookUrl,
               String currency, String brand) {
        public String secret(String name) {
            return secrets.get(name);
        }

        public String requireSecret(String name, String label) {
            String v = secrets.get(name);
            if (v == null || v.isBlank()) throw new GatewayException(label + " is not set for " + gateway.getName());
            return v;
        }

        public String returnUrlFor(String reference) {
            return returnUrl + (returnUrl.contains("?") ? "&" : "?") + "reference=" + reference;
        }
    }

    /**
     * @param orderReference    our order reference, if the webhook carries it
     * @param providerReference the gateway's id, if that is what the webhook carries
     * @param status            set only when the webhook itself is trusted (verified signature, no status API)
     */
    record WebhookOutcome(String orderReference, String providerReference, OrderStatus status, BigDecimal amount, String note) {
        public static WebhookOutcome ignored(String note) {
            return new WebhookOutcome(null, null, null, null, note);
        }
    }

    /** Configuration or protocol problem (shown to the admin; buyers see a generic message). */
    class GatewayException extends RuntimeException {
        public GatewayException(String message) {
            super(message);
        }
    }

    /** Webhook signature did not verify. */
    class InvalidSignatureException extends RuntimeException {
        public InvalidSignatureException(String message) {
            super(message);
        }
    }
}
