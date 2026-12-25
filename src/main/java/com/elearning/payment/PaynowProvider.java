package com.elearning.payment;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Paynow Zimbabwe (https://developers.paynow.co.zw). Every request and response is signed with
 * SHA-512(concatenated field values + integration key), upper-case hex.
 */
@Component
public class PaynowProvider implements PaymentProvider {
    private static final Logger log = LoggerFactory.getLogger(PaynowProvider.class);
    private static final String INITIATE_URL = "https://www.paynow.co.zw/interface/initiatetransaction";
    private static final String REMOTE_URL = "https://www.paynow.co.zw/interface/remotetransaction";

    private final PaymentProperties props;
    private final RestClient http;
    @org.springframework.beans.factory.annotation.Autowired
    private com.elearning.settings.SiteSettingsService siteSettings;

    public PaynowProvider(PaymentProperties props) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return method != PaymentMethod.TEST;
    }

    public boolean isConfigured() {
        PaymentProperties.Paynow p = props.paynow();
        return p != null && notBlank(p.integrationId()) && notBlank(p.integrationKey());
    }

    @Override
    public Initiation initiate(CourseOrder order, String phone, String payerEmail) {
        requireConfigured();
        PaymentMethod method = order.getMethod();

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("id", props.paynow().integrationId());
        fields.put("reference", order.getReference());
        fields.put("amount", order.getTotal().setScale(2, RoundingMode.HALF_UP).toPlainString());
        fields.put("additionalinfo", summary(order));
        String returnUrl = props.returnUrl();
        try { returnUrl = com.elearning.tenant.TenantUrls.frontend(returnUrl, siteSettings.get().publicUrl()); } catch (RuntimeException ignored) { }
        fields.put("returnurl", returnUrl + "?reference=" + order.getReference());
        fields.put("resulturl", com.elearning.tenant.TenantUrls.api(props.resultUrl()));
        fields.put("authemail", notBlank(props.paynow().authEmail()) ? props.paynow().authEmail() : payerEmail);
        if (method.isMobile()) {
            fields.put("phone", phone);
            fields.put("method", method.paynowCode());
        }
        fields.put("status", "Message");
        fields.put("hash", hash(fields));

        Map<String, String> response = post(method.isMobile() ? REMOTE_URL : INITIATE_URL, fields);
        if (!"ok".equalsIgnoreCase(response.get("status"))) {
            String error = response.getOrDefault("error", "Payment could not be started");
            log.warn("Paynow rejected order {}: {}", order.getReference(), error);
            return Initiation.failed(error);
        }
        requireValidHash(response);

        String instructions = response.get("instructions");
        if (response.containsKey("authorizationcode")) {
            instructions = (instructions == null ? "" : instructions + " ")
                    + "InnBucks code: " + response.get("authorizationcode");
        }
        return new Initiation(OrderStatus.PENDING, response.get("browserurl"), instructions,
                response.get("pollurl"), response.get("paynowreference"), null);
    }

    @Override
    public PollResult poll(CourseOrder order) {
        requireConfigured();
        if (order.getPollUrl() == null) {
            return new PollResult(order.getStatus(), order.getProviderReference(), null);
        }
        Map<String, String> response = post(order.getPollUrl(), Map.of());
        requireValidHash(response);
        return toPollResult(response);
    }

    /** Validates a result-URL callback from Paynow. */
    public boolean isValidCallback(Map<String, String> fields) {
        return isConfigured() && hasValidHash(lowerKeys(fields));
    }

    public static OrderStatus mapStatus(String paynowStatus) {
        if (paynowStatus == null) return OrderStatus.PENDING;
        return switch (paynowStatus.trim().toLowerCase(Locale.ROOT)) {
            case "paid", "awaiting delivery", "delivered" -> OrderStatus.PAID;
            case "cancelled" -> OrderStatus.CANCELLED;
            case "failed" -> OrderStatus.FAILED;
            case "refunded" -> OrderStatus.REFUNDED;
            default -> OrderStatus.PENDING; // created, sent, disputed, ...
        };
    }

    // ---------- helpers ----------

    private PollResult toPollResult(Map<String, String> r) {
        BigDecimal amount = null;
        try {
            if (r.get("amount") != null) amount = new BigDecimal(r.get("amount"));
        } catch (NumberFormatException ignored) {
        }
        return new PollResult(mapStatus(r.get("status")), r.get("paynowreference"), amount);
    }

    private Map<String, String> post(String url, Map<String, String> fields) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        fields.forEach(form::add);
        try {
            String body = http.post().uri(url)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            return parse(body);
        } catch (RestClientException e) {
            log.error("Paynow request failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paynow is unavailable, please try again");
        }
    }

    /** Paynow replies with an URL-encoded string: status=Ok&browserurl=...&hash=... (order preserved). */
    static Map<String, String> parse(String body) {
        Map<String, String> map = new LinkedHashMap<>();
        if (body == null) return map;
        for (String pair : body.trim().split("&")) {
            int i = pair.indexOf('=');
            if (i <= 0) continue;
            map.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return map;
    }

    private void requireValidHash(Map<String, String> fields) {
        if (!hasValidHash(fields)) {
            log.error("Paynow response with invalid hash: {}", fields.keySet());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid response signature from Paynow");
        }
    }

    private boolean hasValidHash(Map<String, String> fields) {
        String received = fields.get("hash");
        return received != null && MessageDigest.isEqual(
                received.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                hash(fields).getBytes(StandardCharsets.US_ASCII));
    }

    /** SHA-512 over all values except "hash", in order, followed by the integration key. */
    String hash(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        fields.forEach((k, v) -> {
            if (!"hash".equalsIgnoreCase(k) && v != null) sb.append(v);
        });
        sb.append(props.paynow().integrationKey());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-512").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> lowerKeys(Map<String, String> fields) {
        Map<String, String> m = new LinkedHashMap<>();
        fields.forEach((k, v) -> m.put(k.toLowerCase(Locale.ROOT), v));
        return m;
    }

    private static String summary(CourseOrder order) {
        String titles = order.getItems().stream().map(OrderItem::getCourseTitle).collect(Collectors.joining(", "));
        return titles.length() > 100 ? titles.substring(0, 97) + "..." : titles;
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Paynow is not configured (set PAYNOW_INTEGRATION_ID and PAYNOW_INTEGRATION_KEY)");
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
