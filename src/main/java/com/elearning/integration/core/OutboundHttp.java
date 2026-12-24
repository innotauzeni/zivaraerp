package com.elearning.integration.core;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

/** Small wrapper over java.net.http for webhook deliveries and connector calls. Never throws. */
@Component
public class OutboundHttp {
    /** Size kept in logs / shown in the UI. */
    public static final int MAX_BODY = 64 * 1024;
    /** Largest response read (protects memory); parsing always sees the full body up to this size. */
    public static final int MAX_READ = 20 * 1024 * 1024;
    private static final Set<String> RESTRICTED = Set.of("host", "content-length", "connection", "expect", "upgrade");

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public record Result(int status, String body, long durationMs, String error) {
        public boolean ok() {
            return error == null && status >= 200 && status < 300;
        }
    }

    public Result send(String method, String url, Map<String, String> headers, String body) {
        return send(method, url, headers, body, Duration.ofSeconds(60));
    }

    /** Same, with a custom timeout (e.g. mobile-money approvals that wait for the customer). */
    public Result send(String method, String url, Map<String, String> headers, String body, Duration timeout) {
        Result first = attempt(method, url, headers, body, timeout);
        // the connection never opened, so nothing was sent: one retry is always safe
        if (first.error() != null && (first.error().startsWith("Could not connect") || first.error().equals("Connection timed out"))) {
            try { Thread.sleep(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return first; }
            return attempt(method, url, headers, body, timeout);
        }
        return first;
    }

    private Result attempt(String method, String url, Map<String, String> headers, String body, Duration timeout) {
        long start = System.nanoTime();
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
            if (headers != null) {
                headers.forEach((k, v) -> {
                    if (k != null && !k.isBlank() && v != null && !RESTRICTED.contains(k.toLowerCase())) b.header(k.trim(), v);
                });
            }
            HttpRequest.BodyPublisher pub = body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
            b.method(method.toUpperCase(), pub);
            HttpResponse<String> res = client.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String text = res.body();
            if (text != null && text.length() > MAX_READ) return new Result(res.statusCode(), null, ms(start), "Response is larger than 20 MB");
            return new Result(res.statusCode(), text, ms(start), null);
        } catch (IllegalArgumentException e) {
            return new Result(0, null, ms(start), "Invalid URL or header: " + e.getMessage());
        } catch (java.net.http.HttpConnectTimeoutException e) {
            return new Result(0, null, ms(start), "Connection timed out");
        } catch (java.net.http.HttpTimeoutException e) {
            return new Result(0, null, ms(start), "Timed out");
        } catch (java.net.ConnectException e) {
            return new Result(0, null, ms(start), "Could not connect: " + (e.getMessage() == null ? "connection refused" : e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(0, null, ms(start), "Interrupted");
        } catch (Exception e) {
            return new Result(0, null, ms(start), e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        }
    }

    public static String truncate(String s) {
        if (s == null) return null;
        return s.length() <= MAX_BODY ? s : s.substring(0, MAX_BODY) + "…[truncated]";
    }

    private static long ms(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
