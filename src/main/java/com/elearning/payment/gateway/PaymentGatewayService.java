package com.elearning.payment.gateway;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.integration.core.SecretBox;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderKind;
import com.elearning.order.service.OrderService;
import com.elearning.payment.PaymentMethod;
import com.elearning.payment.PaymentProperties;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaynowProvider;
import com.elearning.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** Admin management of payment gateways, the checkout options list, gateway tests and webhooks. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentGatewayService {
    private final PaymentGatewayRepository repository;
    private final GatewayContexts contexts;
    private final GatewayPresets presets;
    private final PaymentProperties props;
    private final PaynowProvider paynow;
    private final OrderService orderService;
    private final JsonMapper mapper;
    private final EntityManager em;
    private final com.elearning.order.repository.OrderRepository orderRepository;
    private final OppwaDriver oppwa;

    public record GatewayRequest(@NotBlank @Size(max = 100) String name, @Size(max = 60) String code, @NotNull PaymentGateway.Type type,
                                 @Size(max = 300) String description, @Size(max = 40) String icon, Boolean enabled, Boolean testMode,
                                 Boolean requiresPhone, PaymentGateway.Audience availableFor, @Size(max = 200) String currencies, Integer sortOrder,
                                 JsonNode config, /** null value = keep, "" = remove */ Map<String, String> secrets) {
    }

    public record GatewayResponse(Long id, String code, String name, PaymentGateway.Type type, String description, String icon, boolean enabled,
                                  boolean testMode, boolean requiresPhone, PaymentGateway.Audience availableFor, String currencies, int sortOrder,
                                  JsonNode config, Map<String, String> secrets, String webhookUrl, long orders, LocalDateTime createdAt) {
    }

    /** One choice in the checkout's "Pay with" list. */
    public record PaymentOption(String key, PaymentMethod method, Long gatewayId, String label, String hint, String icon,
                                boolean requiresPhone, boolean testMode) {
    }

    public record TestRequest(BigDecimal amount, String phone, String email) {
    }

    public record TestResponse(boolean ok, String status, String redirectUrl, String providerReference, String instructions, String error,
                               String reference, List<GatewayHttp.Call> calls) {
    }

    // ---------- admin ----------

    @Transactional(readOnly = true)
    public List<GatewayResponse> list() {
        return repository.findAllByOrderBySortOrderAscNameAsc().stream().map(this::toResponse).toList();
    }

    public List<GatewayPresets.Preset> presets() {
        return presets.all();
    }

    @Transactional
    public GatewayResponse create(GatewayRequest r) {
        PaymentGateway g = new PaymentGateway();
        String code = slug(r.code() == null || r.code().isBlank() ? r.name() : r.code());
        if (code.isBlank()) throw bad("Give the gateway a code (letters, numbers, dashes)");
        String unique = code;
        for (int i = 2; repository.existsByCode(unique); i++) unique = code + "-" + i;
        g.setCode(unique);
        apply(g, r, new LinkedHashMap<>());
        return toResponse(repository.save(g));
    }

    @Transactional
    public GatewayResponse update(Long id, GatewayRequest r) {
        PaymentGateway g = find(id);
        if (r.type() != g.getType()) throw bad("The gateway type cannot be changed; create a new gateway instead");
        apply(g, r, contexts.secrets(g));
        return toResponse(g);
    }

    @Transactional
    public void delete(Long id) {
        PaymentGateway g = find(id);
        if (orderCount(id) > 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                g.getName() + " has orders; switch it off instead of deleting it so payment history stays intact");
        repository.delete(g);
    }

    private void apply(PaymentGateway g, GatewayRequest r, Map<String, String> secrets) {
        g.setName(r.name().trim());
        g.setType(r.type());
        g.setDescription(blank(r.description()));
        g.setIcon(blank(r.icon()));
        g.setTestMode(r.testMode() == null || r.testMode());
        g.setRequiresPhone(Boolean.TRUE.equals(r.requiresPhone()));
        g.setAvailableFor(r.availableFor() == null ? PaymentGateway.Audience.ALL : r.availableFor());
        g.setCurrencies(r.currencies() == null ? null : blank(r.currencies().replace(" ", "").toUpperCase(Locale.ROOT)));
        g.setSortOrder(r.sortOrder() == null ? 0 : r.sortOrder());
        g.setConfig(r.config() == null || r.config().isNull() ? null : r.config().toString());
        if (r.secrets() != null) {
            r.secrets().forEach((k, v) -> {
                if (k == null || k.isBlank() || v == null) return;
                if (v.isEmpty()) secrets.remove(k.trim()); else secrets.put(k.trim(), v.trim());
            });
            contexts.setSecrets(g, secrets);
        }
        boolean enable = Boolean.TRUE.equals(r.enabled());
        if (enable) validateReady(g, secrets);
        g.setEnabled(enable);
    }

    /** A gateway can only be switched on when it has what it needs. */
    private void validateReady(PaymentGateway g, Map<String, String> secrets) {
        List<String> missing = new ArrayList<>();
        switch (g.getType()) {
            case STRIPE -> { if (!secrets.containsKey("secretKey")) missing.add("secretKey"); }
            case PAYPAL -> { for (String s : List.of("clientId", "clientSecret")) if (!secrets.containsKey(s)) missing.add(s); }
            case IVERI -> { for (String s : List.of("certificateId", "applicationId")) if (!secrets.containsKey(s)) missing.add(s); }
            case OPPWA -> { for (String s : List.of("accessToken", "entityId")) if (!secrets.containsKey(s)) missing.add(s); }
            case CUSTOM -> {
                JsonNode cfg = contexts.config(g);
                String url = cfg.path("initiate").path("url").asString("");
                if (!url.matches("(?i)^https?://[^\\s/]+.*")) missing.add("the “Start payment” URL");
                boolean poll = !cfg.path("poll").path("url").asString("").isBlank();
                boolean signed = !"NONE".equalsIgnoreCase(cfg.path("webhook").path("signatureMode").asString("NONE"));
                if (!poll && !(signed && cfg.path("webhook").path("trustStatus").asBoolean(false))) {
                    missing.add("a way to confirm payments (a “Check status” request, or a signed webhook that is trusted)");
                }
            }
        }
        if (g.isTestMode() == false && g.getType() == PaymentGateway.Type.STRIPE && secrets.getOrDefault("secretKey", "").startsWith("sk_test_")) {
            missing.add("a live Stripe key (sk_live_…) — or keep test mode on");
        }
        if (!missing.isEmpty()) throw bad("Cannot switch on " + g.getName() + " yet: missing " + String.join(", ", missing) + ".");
    }

    private GatewayResponse toResponse(PaymentGateway g) {
        Map<String, String> masked = new LinkedHashMap<>();
        try { contexts.secrets(g).forEach((k, v) -> masked.put(k, SecretBox.mask(v))); } catch (RuntimeException e) { masked.put("error", "unreadable"); }
        return new GatewayResponse(g.getId(), g.getCode(), g.getName(), g.getType(), g.getDescription(), g.getIcon(), g.isEnabled(), g.isTestMode(),
                g.isRequiresPhone(), g.getAvailableFor(), g.getCurrencies(), g.getSortOrder(), contexts.config(g), masked, contexts.webhookUrl(g),
                g.getId() == null ? 0 : orderCount(g.getId()), g.getCreatedAt());
    }

    private long orderCount(Long gatewayId) {
        return ((Number) em.createNativeQuery("select count(*) from orders where gateway_id = ?1").setParameter(1, gatewayId).getSingleResult()).longValue();
    }

    // ---------- checkout ----------

    /** Built-in methods (Paynow, invoice, test) plus enabled gateways, filtered for personal vs organisation purchases. */
    @Transactional(readOnly = true)
    public List<PaymentOption> options(boolean organization) {
        List<PaymentOption> out = new ArrayList<>();
        for (PaymentGateway g : repository.findByEnabledTrueOrderBySortOrderAscNameAsc()) {
            if (!g.supportsCurrency(props.currency())) continue;
            if (organization && g.getAvailableFor() == PaymentGateway.Audience.PERSONAL) continue;
            if (!organization && g.getAvailableFor() == PaymentGateway.Audience.ORGANIZATION) continue;
            out.add(new PaymentOption("gw-" + g.getId(), PaymentMethod.GATEWAY, g.getId(), g.getName(),
                    g.getDescription() == null ? defaultHint(g) : g.getDescription(), g.getIcon() == null ? "credit-card" : g.getIcon(),
                    g.isRequiresPhone(), g.isTestMode()));
        }
        if (paynow.isConfigured()) {
            out.add(new PaymentOption("WEB", PaymentMethod.WEB, null, "Card or Paynow", "Visa, Mastercard, EcoCash, ZimSwitch & more", "credit-card", false, false));
            out.add(new PaymentOption("ECOCASH", PaymentMethod.ECOCASH, null, "EcoCash", "Approve the prompt on your phone", "smartphone", true, false));
            out.add(new PaymentOption("ONEMONEY", PaymentMethod.ONEMONEY, null, "OneMoney", "Approve the prompt on your phone", "smartphone", true, false));
            out.add(new PaymentOption("INNBUCKS", PaymentMethod.INNBUCKS, null, "InnBucks", "Get a code to pay", "smartphone", true, false));
        }
        if (organization) {
            out.add(new PaymentOption("INVOICE", PaymentMethod.INVOICE, null, "Invoice / bank transfer", "Access starts when payment is confirmed", "file-text", false, false));
        }
        if (props.testProviderEnabled()) {
            out.add(new PaymentOption("TEST", PaymentMethod.TEST, null, "Test payment", "Development only — pays instantly", "flask-conical", false, true));
        }
        return out;
    }

    private static String defaultHint(PaymentGateway g) {
        return switch (g.getType()) {
            case STRIPE -> "Visa, Mastercard and wallets";
            case PAYPAL -> "PayPal account or card";
            case IVERI -> "Approve on your phone with your EcoCash PIN";
            case OPPWA -> "ZimSwitch, Visa or Mastercard card";
            case CUSTOM -> g.isRequiresPhone() ? "Approve on your phone" : "Secure payment page";
        };
    }

    // ---------- test ----------

    /** Starts a small real payment request (no order is saved) and shows every HTTP call made. */
    public TestResponse test(Long id, TestRequest r) {
        PaymentGateway g = find(id);
        CourseOrder fake = new CourseOrder();
        fake.setReference("TEST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        fake.setKind(OrderKind.COURSES);
        fake.setMethod(PaymentMethod.GATEWAY);
        fake.setCurrency(props.currency());
        BigDecimal amount = r == null || r.amount() == null || r.amount().signum() <= 0 ? BigDecimal.ONE : r.amount();
        fake.setTotal(amount);
        fake.setSubtotal(amount);
        fake.setDiscountTotal(BigDecimal.ZERO);
        String email = r == null || r.email() == null || r.email().isBlank() ? "test.buyer@example.com" : r.email().trim();
        User buyer = new User();
        buyer.setFullName("Test Buyer");
        buyer.setEmail(email);
        fake.setUser(buyer);
        String phone = r == null ? null : r.phone();
        fake.setPhone(phone);
        GatewayHttp.startTrace();
        try {
            Initiation i = contexts.driver(g).initiate(contexts.ctx(g), fake, phone, email);
            return new TestResponse(i.error() == null, i.status().name(), i.redirectUrl(), i.providerReference(), i.instructions(), i.error(),
                    fake.getReference(), GatewayHttp.stopTrace());
        } catch (RuntimeException e) {
            return new TestResponse(false, "FAILED", null, null, null, e.getMessage(), fake.getReference(), GatewayHttp.stopTrace());
        }
    }

    // ---------- hosted payment page (OPPWA widget) ----------

    @Transactional(readOnly = true)
    public String paymentPage(String code, String checkoutId, String reference, String integrity) {
        PaymentGateway g = repository.findByCode(code).filter(x -> x.getType() == PaymentGateway.Type.OPPWA)
                .orElseThrow(() -> new ResourceNotFoundException("Unknown payment page"));
        String amountLabel;
        CourseOrder order = orderRepository.findDetailedByReference(reference).orElse(null);
        if (order != null) {
            if (order.getGateway() == null || !order.getGateway().getId().equals(g.getId()) || !checkoutId.equals(order.getProviderReference())) {
                throw new ResourceNotFoundException("Unknown payment page");
            }
            if (order.getStatus() != com.elearning.order.entity.OrderStatus.PENDING) throw bad("This order is already " + order.getStatus().name().toLowerCase(Locale.ROOT));
            amountLabel = order.getCurrency() + " " + order.getTotal().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        } else if (reference.startsWith("TEST-")) {
            amountLabel = "Test payment";
        } else {
            throw new ResourceNotFoundException("Unknown payment page");
        }
        return oppwa.paymentPage(contexts.ctx(g), checkoutId, reference, integrity, amountLabel);
    }

    // ---------- webhooks ----------

    public void webhook(String code, Map<String, String> headers, String body) {
        PaymentGateway g = repository.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Unknown gateway"));
        GatewayDriver.WebhookOutcome o;
        try {
            o = contexts.driver(g).webhook(contexts.ctx(g), headers, body);
        } catch (GatewayDriver.InvalidSignatureException e) {
            log.warn("Rejected {} webhook: {}", code, e.getMessage());
            throw bad("Invalid signature");
        } catch (RuntimeException e) {
            log.warn("Could not read {} webhook: {}", code, e.getMessage());
            throw bad("Unreadable webhook");
        }
        if (o.orderReference() == null && o.providerReference() == null) {
            log.debug("{} webhook ignored: {}", code, o.note());
            return;
        }
        orderService.onGatewayNotification(g.getId(), o.orderReference(), o.providerReference(), o.status(), o.amount());
    }

    // ---------- helpers ----------

    private PaymentGateway find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Payment gateway not found"));
    }

    private static String slug(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
