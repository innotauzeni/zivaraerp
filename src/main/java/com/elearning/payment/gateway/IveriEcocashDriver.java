package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * EcoCash through the iVeri Enterprise WebAPI (POST /api/transactions, Command "Debit").
 * The phone number is sent as a PAN (prefix 910012 + number); iVeri pushes a USSD prompt and the call returns when
 * the customer approves or declines, so it runs in the background after the order is saved.
 * Secrets: certificateId, applicationId. Test mode sends Mode "Test", otherwise "LIVE".
 */
@Slf4j
@Component
public class IveriEcocashDriver implements GatewayDriver {
    private static final String DEFAULT_ENDPOINT = "https://portal.host.iveri.com/api/transactions";

    private final GatewayHttp http;
    private final JsonMapper mapper;
    private final ApplicationEventPublisher events;
    private final ThreadPoolTaskExecutor executor;

    public IveriEcocashDriver(GatewayHttp http, JsonMapper mapper, ApplicationEventPublisher events,
                              @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.http = http;
        this.mapper = mapper;
        this.events = events;
        this.executor = executor;
    }

    @Override
    public PaymentGateway.Type type() { return PaymentGateway.Type.IVERI; }

    @Override
    public Initiation initiate(Ctx ctx, CourseOrder order, String phone, String payerEmail) {
        String certificateId = ctx.requireSecret("certificateId", "iVeri certificate ID");
        String applicationId = ctx.requireSecret("applicationId", "iVeri application ID");
        String mobile = normalize(phone, ctx.config().path("phoneFormat").asString("LOCAL"));
        if (mobile == null) return Initiation.failed("Enter a valid EcoCash number, e.g. 0771234567");
        ObjectNode payload = payload(ctx, certificateId, applicationId, order, mobile);
        String endpoint = ctx.config().path("endpoint").asString(DEFAULT_ENDPOINT);
        Duration timeout = Duration.ofSeconds(Math.max(30, ctx.config().path("timeoutSeconds").asInt(180)));
        String instructions = "Check your phone (" + phone + ") and enter your EcoCash PIN to approve "
                + order.getCurrency() + " " + order.getTotal().setScale(2, RoundingMode.HALF_UP).toPlainString() + ".";

        if (GatewayHttp.isTracing()) {
            // admin "Test" button: run now so the request and reply are shown
            Outcome o = debit(endpoint, payload, timeout);
            if (o.status == OrderStatus.PAID) return new Initiation(OrderStatus.PAID, null, "Approved: " + o.reason, null, o.providerReference, null);
            return Initiation.failed(o.reason);
        }
        Long gatewayId = ctx.gateway().getId();
        String reference = order.getReference();
        Runnable task = () -> {
            Outcome o = debit(endpoint, payload, timeout);
            events.publishEvent(new GatewayResultListener.GatewayResult(gatewayId, reference, o.providerReference, o.status, o.amount,
                    o.status == OrderStatus.PAID ? null : o.reason));
        };
        // start only once the order is committed, so the result can always find it
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { executor.execute(task); }
            });
        } else {
            executor.execute(task);
        }
        return new Initiation(OrderStatus.PENDING, null, instructions, null, null, null);
    }

    /** The result is delivered by the background debit; nothing to ask iVeri here. */
    @Override
    public PollResult poll(Ctx ctx, CourseOrder order) {
        return new PollResult(OrderStatus.PENDING, null, null);
    }

    @Override
    public WebhookOutcome webhook(Ctx ctx, Map<String, String> headers, String body) {
        return WebhookOutcome.ignored("iVeri EcoCash results arrive on the debit reply");
    }

    private record Outcome(OrderStatus status, String providerReference, BigDecimal amount, String reason) {
    }

    private Outcome debit(String endpoint, ObjectNode payload, Duration timeout) {
        GatewayHttp.Response r = http.json("POST", endpoint, Map.of(), payload, timeout);
        if (r.error() != null) {
            String msg = r.error().contains("Timed out")
                    ? "No answer from EcoCash in time. If money was deducted it will be reversed; please try again."
                    : "EcoCash is not reachable right now (" + r.error() + ")";
            return new Outcome(OrderStatus.FAILED, null, null, msg);
        }
        JsonNode tx = r.json() == null ? null : r.json().path("Transaction");
        if (!r.ok() || tx == null || tx.isMissingNode()) return new Outcome(OrderStatus.FAILED, null, null, "EcoCash: " + r.describe());
        JsonNode result = tx.path("Result");
        String code = result.path("Code").asString("");
        String desc = join(result.path("Description").asString(null), result.path("AcquirerDescription").asString(null));
        String index = tx.path("TransactionIndex").asString(null);
        if ("0".equals(code)) {
            BigDecimal amount = null;
            String cents = tx.path("Amount").asString(null);
            if (cents != null && cents.matches("\\d+")) amount = new BigDecimal(cents).movePointLeft(2);
            return new Outcome(OrderStatus.PAID, index, amount, desc == null ? "Approved" : desc);
        }
        return new Outcome(OrderStatus.FAILED, index, null, "EcoCash: " + (desc == null ? "payment declined (code " + code + ")" : desc));
    }

    private ObjectNode payload(Ctx ctx, String certificateId, String applicationId, CourseOrder order, String mobile) {
        ObjectNode p = mapper.createObjectNode();
        p.put("Version", "2.0");
        p.put("CertificateID", certificateId);
        p.put("ProductType", "Enterprise");
        p.put("ProductVersion", "WebAPI");
        p.put("Direction", "Request");
        ObjectNode t = p.putObject("Transaction");
        t.put("Category", "Transaction");
        t.put("Command", "Debit");
        t.put("ApplicationID", applicationId);
        t.put("Mode", ctx.gateway().isTestMode() ? "Test" : "LIVE");
        t.put("MerchantReference", order.getReference());
        t.put("Amount", String.valueOf(order.getTotal().movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()));
        t.put("Currency", order.getCurrency());
        t.put("PAN", ctx.config().path("panPrefix").asString("910012") + mobile);
        t.put("ExpiryDate", LocalDate.now().plusDays(30).format(DateTimeFormatter.ofPattern("ddMM")));
        t.put("MerchantCity", ctx.config().path("merchantCity").asString("Harare"));
        return p;
    }

    /** LOCAL: 0771234567 (as in the iVeri sample); INTL: 263771234567. */
    static String normalize(String phone, String format) {
        if (phone == null) return null;
        String digits = phone.replaceAll("[^0-9]", "");
        String local = digits.startsWith("263") && digits.length() == 12 ? "0" + digits.substring(3) : digits;
        if (!local.matches("07\\d{8}")) return null;
        return "INTL".equalsIgnoreCase(format) ? "263" + local.substring(1) : local;
    }

    private static String join(String a, String b) {
        if (a == null || a.isBlank()) return b == null || b.isBlank() ? null : b;
        return b == null || b.isBlank() || b.equalsIgnoreCase(a) ? a : a + " – " + b;
    }
}
