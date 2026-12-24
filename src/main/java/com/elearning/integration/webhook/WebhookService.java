package com.elearning.integration.webhook;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.Paging;
import com.elearning.integration.core.OutboundHttp;
import com.elearning.integration.core.SampleFactory;
import com.elearning.integration.core.SecretBox;
import com.elearning.integration.webhook.Webhooks.IntegrationEvent;
import com.elearning.organization.repository.OrganizationRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/** Webhook endpoints, signed deliveries with retries, delivery logs and the event catalogue. */
@Slf4j
@Service
public class WebhookService {
    private static final int MAX_ATTEMPTS = 6;
    private static final Duration[] BACKOFF = {Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2), Duration.ofHours(6)};
    private static final Set<String> ORG_DOCUMENTS = Set.of("ORGANIZATION", "ORG_MEMBER", "SUBSCRIPTION", "SEAT");

    private final WebhookEndpointRepository endpoints;
    private final WebhookDeliveryRepository deliveries;
    private final OrganizationRepository organizations;
    private final ListenerRegistry listeners;
    private final Webhooks webhooks;
    private final SecretBox secrets;
    private final OutboundHttp http;
    private final JsonMapper mapper;
    private final TransactionTemplate tx;
    private final ThreadPoolTaskExecutor executor;
    private final String headerPrefix;
    private final String userAgent;
    private volatile List<EventInfo> catalog;

    public WebhookService(WebhookEndpointRepository endpoints, WebhookDeliveryRepository deliveries,
                          OrganizationRepository organizations, ListenerRegistry listeners, Webhooks webhooks, SecretBox secrets,
                          OutboundHttp http, JsonMapper mapper, TransactionTemplate tx,
                          @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor,
                          @Value("${app.brand-name:Zivara}") String brand) {
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.organizations = organizations;
        this.listeners = listeners;
        this.webhooks = webhooks;
        this.secrets = secrets;
        this.http = http;
        this.mapper = mapper;
        this.tx = tx;
        this.executor = executor;
        String clean = brand.replaceAll("[^A-Za-z0-9]", "");
        this.headerPrefix = "X-" + (clean.isEmpty() ? "Platform" : clean);
        this.userAgent = (clean.isEmpty() ? "Platform" : clean) + "-Webhooks/1.0";
    }

    // ---------- DTOs ----------

    public record EventInfo(String name, String group, String documentType, String description, JsonNode samplePayload,
                            Map<String, String> fields) {
    }

    public record EndpointRequest(@NotBlank @Size(max = 150) String name, @NotBlank @Size(max = 1000) String url,
                                  @NotBlank String eventType, Long companyId, @Size(max = 500) String description,
                                  Map<String, String> customHeaders, Boolean active) {
    }

    public record EndpointResponse(Long id, String name, String url, String eventType, Long companyId, String companyName,
                                   String description, Map<String, String> customHeaders, boolean active, String secretPreview,
                                   LocalDateTime lastDeliveryAt, String lastStatus, LocalDateTime createdAt) {
    }

    public record SecretResponse(String secret, String signatureHeader, String howToVerify) {
    }

    public record DeliveryResponse(Long id, Long endpointId, String endpointName, String eventType, String documentType,
                                   String documentId, Long companyId, WebhookDelivery.Status status, int attempts,
                                   Integer responseStatus, String error, Long durationMs, LocalDateTime nextAttemptAt,
                                   LocalDateTime deliveredAt, LocalDateTime createdAt) {
    }

    public record DeliveryDetail(DeliveryResponse delivery, String url, Map<String, String> requestHeaders, String payload,
                                 String responseBody) {
    }

    public record Stats(long success, long failed, long retrying, long pending) {
    }

    // ---------- catalogue ----------

    public List<EventInfo> catalog() {
        List<EventInfo> c = catalog;
        if (c == null) {
            List<EventInfo> out = new ArrayList<>();
            for (WebhookEvent e : WebhookEvent.values()) {
                Long company = ORG_DOCUMENTS.contains(e.documentType()) ? 1L : null;
                ObjectNode env = webhooks.envelope(e, 123, company, SampleFactory.sample(e.documentClass()));
                env.put("occurredAt", "2025-01-15T10:00:00.000000Z");
                out.add(new EventInfo(e.name(), e.group(), e.documentType(), e.description(), env,
                        com.elearning.integration.core.JsonPaths.flatten(env)));
            }
            catalog = c = List.copyOf(out);
        }
        return c;
    }

    public EventInfo info(String event) {
        return catalog().stream().filter(i -> i.name().equals(event)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown event: " + event));
    }

    // ---------- endpoints ----------

    @Transactional(readOnly = true)
    public List<EndpointResponse> list() {
        return endpoints.findAllByOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public SecretResponse create(EndpointRequest r) {
        WebhookEndpoint w = new WebhookEndpoint();
        String secret = SecretBox.newSigningSecret();
        w.setSecretEnc(secrets.encrypt(secret));
        apply(w, r);
        endpoints.save(w);
        afterChange();
        return secretResponse(secret);
    }

    @Transactional
    public EndpointResponse update(Long id, EndpointRequest r) {
        WebhookEndpoint w = find(id);
        apply(w, r);
        afterChange();
        return toResponse(w);
    }

    @Transactional
    public void delete(Long id) {
        endpoints.delete(find(id));
        afterChange();
    }

    @Transactional(readOnly = true)
    public SecretResponse revealSecret(Long id) {
        return secretResponse(secrets.decrypt(find(id).getSecretEnc()));
    }

    @Transactional
    public SecretResponse rotateSecret(Long id) {
        String secret = SecretBox.newSigningSecret();
        find(id).setSecretEnc(secrets.encrypt(secret));
        return secretResponse(secret);
    }

    private SecretResponse secretResponse(String secret) {
        return new SecretResponse(secret, headerPrefix + "-Signature",
                "Compute HMAC-SHA256 over \"{" + headerPrefix + "-Timestamp}.{raw body}\" with this secret and compare it (hex) "
                        + "with the value after \"sha256=\" in " + headerPrefix + "-Signature.");
    }

    private void apply(WebhookEndpoint w, EndpointRequest r) {
        String url = r.url().trim();
        if (!url.matches("(?i)^https?://.+")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL must start with http:// or https://");
        if (!WebhookEvent.isValidSubscription(r.eventType())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown event type");
        if (r.companyId() != null && !organizations.existsById(r.companyId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Organisation not found");
        }
        w.setName(r.name().trim());
        w.setUrl(url);
        w.setEventType(r.eventType());
        w.setCompanyId(r.companyId());
        w.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().trim());
        w.setCustomHeaders(r.customHeaders() == null || r.customHeaders().isEmpty() ? null : mapper.writeValueAsString(r.customHeaders()));
        if (r.active() != null) w.setActive(r.active());
    }

    private void afterChange() {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() { listeners.refresh(); }
                });
    }

    private WebhookEndpoint find(Long id) {
        return endpoints.findById(id).orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint not found"));
    }

    private Map<String, String> headersOf(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }

    private EndpointResponse toResponse(WebhookEndpoint w) {
        String company = w.getCompanyId() == null ? null : organizations.findById(w.getCompanyId()).map(o -> o.getName()).orElse(null);
        String preview;
        try { preview = SecretBox.mask(secrets.decrypt(w.getSecretEnc())); } catch (RuntimeException e) { preview = "unreadable"; }
        return new EndpointResponse(w.getId(), w.getName(), w.getUrl(), w.getEventType(), w.getCompanyId(), company,
                w.getDescription(), headersOf(w.getCustomHeaders()), w.isActive(), preview, w.getLastDeliveryAt(),
                w.getLastStatus(), w.getCreatedAt());
    }

    // ---------- delivering ----------

    /** Called by the dispatcher (background thread) after the business transaction committed. */
    public void deliverAll(IntegrationEvent e) {
        List<Long> ids = tx.execute(s -> {
            String payload = mapper.writeValueAsString(e.envelope());
            List<Long> created = new ArrayList<>();
            for (WebhookEndpoint w : endpoints.findTargets(e.event().name(), e.companyId())) {
                created.add(newDelivery(w, e.event().name(), e.event().documentType(),
                        e.envelope().path("documentId").asString(null), e.companyId(), payload).getId());
            }
            return created;
        });
        if (ids != null) ids.forEach(this::attempt);
    }

    private WebhookDelivery newDelivery(WebhookEndpoint w, String event, String documentType, String documentId, Long companyId, String payload) {
        WebhookDelivery d = new WebhookDelivery();
        d.setEndpoint(w);
        d.setEventType(event);
        d.setDocumentType(documentType);
        d.setDocumentId(documentId);
        d.setCompanyId(companyId);
        d.setPayload(payload);
        d.setStatus(WebhookDelivery.Status.PENDING);
        return deliveries.save(d);
    }

    private record Prepared(String url, Map<String, String> headers, String body) {
    }

    /** Sends one delivery now and records the outcome (schedules a retry on failure). */
    public void attempt(Long deliveryId) {
        Prepared p = tx.execute(s -> {
            WebhookDelivery d = deliveries.findById(deliveryId).orElse(null);
            if (d == null || d.getStatus() == WebhookDelivery.Status.SUCCESS) return null;
            WebhookEndpoint w = d.getEndpoint();
            return new Prepared(w.getUrl(), signedHeaders(w, d), d.getPayload());
        });
        if (p == null) return;
        OutboundHttp.Result res = http.send("POST", p.url(), p.headers(), p.body());
        tx.executeWithoutResult(s -> {
            WebhookDelivery d = deliveries.findById(deliveryId).orElse(null);
            if (d == null) return;
            d.setAttempts(d.getAttempts() + 1);
            d.setResponseStatus(res.status() == 0 ? null : res.status());
            d.setResponseBody(OutboundHttp.truncate(res.body()));
            d.setDurationMs(res.durationMs());
            d.setError(res.ok() ? null : clip(res.error() != null ? res.error() : "HTTP " + res.status(), 1000));
            if (res.ok()) {
                d.setStatus(WebhookDelivery.Status.SUCCESS);
                d.setDeliveredAt(LocalDateTime.now());
                d.setNextAttemptAt(null);
            } else if (d.getAttempts() >= MAX_ATTEMPTS) {
                d.setStatus(WebhookDelivery.Status.FAILED);
                d.setNextAttemptAt(null);
            } else {
                d.setStatus(WebhookDelivery.Status.RETRYING);
                d.setNextAttemptAt(LocalDateTime.now().plus(BACKOFF[Math.min(d.getAttempts() - 1, BACKOFF.length - 1)]));
            }
            WebhookEndpoint w = d.getEndpoint();
            w.setLastDeliveryAt(LocalDateTime.now());
            w.setLastStatus(d.getStatus().name());
        });
    }

    private Map<String, String> signedHeaders(WebhookEndpoint w, WebhookDelivery d) {
        Map<String, String> h = new LinkedHashMap<>(headersOf(w.getCustomHeaders()));
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        h.put("Content-Type", "application/json");
        h.put("User-Agent", userAgent);
        h.put(headerPrefix + "-Event", d.getEventType());
        h.put(headerPrefix + "-Delivery", String.valueOf(d.getId()));
        h.put(headerPrefix + "-Timestamp", ts);
        h.put(headerPrefix + "-Signature", "sha256=" + hmac(secrets.decrypt(w.getSecretEnc()), ts + "." + d.getPayload()));
        return h;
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

    /** Retries whose time has come (every 30 s). */
    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void retryDue() {
        try {
            List<Long> due = tx.execute(s -> {
                List<Long> ids = deliveries.dueForRetry(LocalDateTime.now(), PageRequest.of(0, 50));
                deliveries.findAllById(ids).forEach(d -> d.setStatus(WebhookDelivery.Status.PENDING)); // claim
                return ids;
            });
            if (due != null) due.forEach(id -> executor.execute(() -> attempt(id)));
        } catch (RuntimeException e) {
            log.warn("Webhook retry poll failed: {}", e.getMessage());
        }
    }

    /** Keeps 30 days of finished deliveries. */
    @Scheduled(cron = "0 30 3 * * *")
    public void purgeOld() {
        tx.executeWithoutResult(s -> deliveries.purgeBefore(LocalDateTime.now().minusDays(30)));
    }

    /** Sends the endpoint's event with sample data (or a Ping for "all events") right now. */
    public DeliveryDetail sendTest(Long endpointId) {
        Long id = tx.execute(s -> {
            WebhookEndpoint w = find(endpointId);
            WebhookEvent ev = WebhookEvent.ALL.equals(w.getEventType()) ? WebhookEvent.Ping : WebhookEvent.parse(w.getEventType());
            Object doc = ev == WebhookEvent.Ping
                    ? new WebhookDocuments.PingDocument("Test from " + userAgent + ": your endpoint is reachable.", LocalDateTime.now())
                    : SampleFactory.sample(ev.documentClass());
            ObjectNode env = webhooks.envelope(ev, ev == WebhookEvent.Ping ? null : 123, w.getCompanyId(), doc);
            return newDelivery(w, ev.name(), ev.documentType(), env.path("documentId").asString(null), w.getCompanyId(),
                    mapper.writeValueAsString(env)).getId();
        });
        attempt(id);
        return tx.execute(st -> detail(id));
    }

    /** Sends a stored payload again as a new delivery. */
    public DeliveryDetail resend(Long deliveryId) {
        Long id = tx.execute(s -> {
            WebhookDelivery old = deliveries.findById(deliveryId).orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
            return newDelivery(old.getEndpoint(), old.getEventType(), old.getDocumentType(), old.getDocumentId(), old.getCompanyId(),
                    old.getPayload()).getId();
        });
        attempt(id);
        return tx.execute(st -> detail(id));
    }

    // ---------- logs ----------

    @Transactional(readOnly = true)
    public Page<DeliveryResponse> deliveries(Long endpointId, WebhookDelivery.Status status, String event, String q, int page, int size) {
        return deliveries.search(endpointId, status, event == null || event.isBlank() ? null : event, Paging.like(q), Paging.of(page, size))
                .map(this::toDelivery);
    }

    @Transactional(readOnly = true)
    public DeliveryDetail detail(Long id) {
        WebhookDelivery d = deliveries.findById(id).orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
        Map<String, String> headers = new LinkedHashMap<>(headersOf(d.getEndpoint().getCustomHeaders()));
        headers.put("Content-Type", "application/json");
        headers.put("User-Agent", userAgent);
        headers.put(headerPrefix + "-Event", d.getEventType());
        headers.put(headerPrefix + "-Delivery", String.valueOf(d.getId()));
        headers.put(headerPrefix + "-Timestamp", "(unix seconds at send time)");
        headers.put(headerPrefix + "-Signature", "sha256=…");
        String pretty;
        try { pretty = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(d.getPayload())); }
        catch (RuntimeException e) { pretty = d.getPayload(); }
        return new DeliveryDetail(toDelivery(d), d.getEndpoint().getUrl(), headers, pretty, d.getResponseBody());
    }

    @Transactional(readOnly = true)
    public Stats stats() {
        long ok = 0, failed = 0, retrying = 0, pending = 0;
        for (Object[] r : deliveries.countByStatusSince(LocalDateTime.now().minusDays(1))) {
            long n = ((Number) r[1]).longValue();
            switch ((WebhookDelivery.Status) r[0]) {
                case SUCCESS -> ok = n;
                case FAILED -> failed = n;
                case RETRYING -> retrying = n;
                case PENDING -> pending = n;
            }
        }
        return new Stats(ok, failed, retrying, pending);
    }

    private DeliveryResponse toDelivery(WebhookDelivery d) {
        return new DeliveryResponse(d.getId(), d.getEndpoint().getId(), d.getEndpoint().getName(), d.getEventType(), d.getDocumentType(),
                d.getDocumentId(), d.getCompanyId(), d.getStatus(), d.getAttempts(), d.getResponseStatus(), d.getError(), d.getDurationMs(),
                d.getNextAttemptAt(), d.getDeliveredAt(), d.getCreatedAt());
    }

    private static String clip(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
