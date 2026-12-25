package com.elearning.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.integration.core.SecretBox;
import com.elearning.settings.SiteSettingsService;
import com.elearning.tenant.TenantContext;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** Admin → File storage: choose the platform's storage or the school's own S3-compatible bucket, test it, and copy files across. */
@Service
public class StorageSettingsService {
    private static final Logger log = LoggerFactory.getLogger(StorageSettingsService.class);

    private final StorageSettingsRepository repository;
    private final StorageRouter router;
    private final SecretBox secrets;
    private final SiteSettingsService siteSettings;
    private final ThreadPoolTaskExecutor executor;
    private final Map<String, CopyJob> jobs = new ConcurrentHashMap<>();

    public StorageSettingsService(StorageSettingsRepository repository, StorageRouter router, SecretBox secrets, SiteSettingsService siteSettings,
                                  @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.repository = repository;
        this.router = router;
        this.secrets = secrets;
        this.siteSettings = siteSettings;
        this.executor = executor;
    }

    public record Request(
            @Pattern(regexp = "DEFAULT|S3", message = "Provider must be DEFAULT or S3") String provider,
            @Size(max = 30) String preset,
            @Size(max = 100) String bucket,
            @Size(max = 50) String region,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Endpoint must start with https://") String endpoint,
            @Size(max = 200) String accessKey,
            /** null = keep the saved secret */ @Size(max = 500) String secretKey,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Public URL must start with https://") String publicBaseUrl,
            Boolean pathStyle,
            @Size(max = 100) String keyPrefix,
            Boolean copyExisting) {
    }

    public record View(String provider, String preset, String bucket, String region, String endpoint, String accessKey, String secretMasked,
                       String publicBaseUrl, boolean pathStyle, String keyPrefix, String platformStorage, String current,
                       boolean platformIsLocal, CopyStatus copy) {
    }

    public record TestResult(boolean ok, String message, List<String> steps) {
    }

    public record CopyStatus(String state, int total, int copied, int skipped, int failed, String lastError, String from, String to,
                             LocalDateTime startedAt, LocalDateTime finishedAt) {
    }

    private static final class CopyJob {
        volatile String state = "RUNNING";
        volatile int total;
        final AtomicInteger copied = new AtomicInteger(), skipped = new AtomicInteger(), failed = new AtomicInteger();
        volatile String lastError;
        String from, to;
        final LocalDateTime startedAt = LocalDateTime.now();
        volatile LocalDateTime finishedAt;

        CopyStatus status() {
            return new CopyStatus(state, total, copied.get(), skipped.get(), failed.get(), lastError, from, to, startedAt, finishedAt);
        }
    }

    public View get() {
        StorageSettings s = repository.findById(1L).orElseGet(StorageSettings::new);
        String secret = null;
        try { secret = secrets.decrypt(s.getSecretKeyEnc()); } catch (RuntimeException ignored) { }
        CopyJob job = jobs.get(TenantContext.code());
        return new View(s.getProvider(), s.getPreset(), s.getBucket(), s.getRegion(), s.getEndpoint(), s.getAccessKey(),
                secret == null || secret.isBlank() ? null : SecretBox.mask(secret), s.getPublicBaseUrl(), s.isPathStyle(), s.getKeyPrefix(),
                router.platform().describe(), router.describe(), router.platform() instanceof LocalStorageService, job == null ? null : job.status());
    }

    /** Uploads, reads back and deletes a small file, reporting each step in plain words. */
    public TestResult test(Request r) {
        if (!"S3".equals(r.provider())) {
            return new TestResult(true, "The platform storage is managed by the platform administrator.", List.of("Uses " + router.platform().describe()));
        }
        List<String> steps = new ArrayList<>();
        S3StorageService s3;
        try {
            s3 = (S3StorageService) router.build(toEntity(r, current())).delegate();
        } catch (RuntimeException e) {
            return new TestResult(false, "Settings are incomplete: " + e.getMessage(), steps);
        }
        String key = StorageRouter.normalizePrefix(r.keyPrefix()) + "zivara-connection-test/" + UUID.randomUUID() + ".txt";
        byte[] body = "Zivara storage test".getBytes(StandardCharsets.UTF_8);
        try (s3) {
            s3.put(key, new ByteArrayInputStream(body), body.length, "text/plain");
            steps.add("Uploaded a test file");
            if (!s3.exists(key)) return new TestResult(false, "The file was uploaded but could not be found again.", steps);
            try (InputStream in = s3.open(key)) {
                if (!new String(in.readAllBytes(), StandardCharsets.UTF_8).equals("Zivara storage test")) {
                    return new TestResult(false, "The file read back did not match what was uploaded.", steps);
                }
            }
            steps.add("Read it back");
            steps.add("Public files will load from " + s3.publicUrl("…"));
            s3.delete(key);
            steps.add("Deleted the test file");
            return new TestResult(true, "Connected to " + s3.describe() + ".", steps);
        } catch (IOException | RuntimeException e) {
            return new TestResult(false, friendly(e), steps);
        }
    }

    public View save(Request r) {
        if (r.provider() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose where files are stored");
        StorageSettings current = current();
        if ("S3".equals(r.provider())) {
            if (r.bucket() == null || r.bucket().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bucket name is required");
            TestResult t = test(r);
            if (!t.ok()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Connection test failed: " + t.message());
        }
        CopyJob running = jobs.get(TenantContext.code());
        if (running != null && "RUNNING".equals(running.state)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Files are still being copied; wait until it finishes");

        StorageRouter.Route from = router.route();
        repository.save(toEntity(r, current));
        router.evict();
        siteSettings.evict();
        StorageRouter.Route to = router.route();
        if (Boolean.TRUE.equals(r.copyExisting()) && from.delegate() != to.delegate()) startCopy(from, to);
        return get();
    }

    private StorageSettings current() {
        return repository.findById(1L).orElseGet(StorageSettings::new);
    }

    private StorageSettings toEntity(Request r, StorageSettings e) {
        e.setProvider(r.provider());
        if ("S3".equals(r.provider())) {
            e.setPreset(blank(r.preset()));
            e.setBucket(blank(r.bucket()));
            e.setRegion(blank(r.region()));
            e.setEndpoint(blank(r.endpoint()) == null ? null : r.endpoint().trim().replaceAll("/+$", ""));
            e.setAccessKey(blank(r.accessKey()));
            if (r.secretKey() != null) e.setSecretKeyEnc(r.secretKey().isBlank() ? null : secrets.encrypt(r.secretKey().trim()));
            e.setPublicBaseUrl(blank(r.publicBaseUrl()) == null ? null : r.publicBaseUrl().trim().replaceAll("/+$", ""));
            e.setPathStyle(r.pathStyle() == null || r.pathStyle());
            e.setKeyPrefix(blank(r.keyPrefix()));
        }
        return e;
    }

    // ------------------------------------------------------------------ copying existing files
    private void startCopy(StorageRouter.Route from, StorageRouter.Route to) {
        CopyJob job = new CopyJob();
        job.from = from.delegate().describe();
        job.to = to.delegate().describe();
        jobs.put(TenantContext.code(), job);
        boolean platformMain = TenantContext.isDefault() && !from.own();
        executor.execute(() -> {
            try {
                String prefix = from.own() ? from.prefix() : (TenantContext.isDefault() ? "" : from.prefix());
                List<String> keys = from.delegate().list(prefix).stream()
                        .filter(k -> !(platformMain && k.startsWith("tenants/")))     // other schools' files
                        .filter(k -> !k.contains("zivara-connection-test/"))
                        .toList();
                job.total = keys.size();
                for (String key : keys) {
                    try {
                        if (to.delegate().exists(key)) { job.skipped.incrementAndGet(); continue; }
                        Path tmp = Files.createTempFile("zivara-copy-", ".bin");
                        try {
                            try (InputStream in = from.delegate().open(key)) { Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING); }
                            try (InputStream in = Files.newInputStream(tmp)) { to.delegate().put(key, in, Files.size(tmp), contentType(key)); }
                        } finally {
                            Files.deleteIfExists(tmp);
                        }
                        job.copied.incrementAndGet();
                    } catch (IOException | RuntimeException e) {
                        job.failed.incrementAndGet();
                        job.lastError = key + ": " + friendly(e);
                    }
                }
                job.state = job.failed.get() == 0 ? "DONE" : "DONE_WITH_ERRORS";
            } catch (IOException | RuntimeException e) {
                job.state = "FAILED";
                job.lastError = friendly(e);
                log.warn("Storage copy failed for {}: {}", TenantContext.code(), e.getMessage());
            } finally {
                job.finishedAt = LocalDateTime.now();
            }
        });
    }

    public CopyStatus copyStatus() {
        CopyJob job = jobs.get(TenantContext.code());
        return job == null ? null : job.status();
    }

    static String contentType(String key) {
        String k = key.toLowerCase();
        if (k.endsWith(".vtt")) return "text/vtt";
        if (k.endsWith(".webm")) return "video/webm";
        if (k.endsWith(".mp4")) return "video/mp4";
        if (k.endsWith(".webp")) return "image/webp";
        if (k.endsWith(".svg")) return "image/svg+xml";
        String guess = URLConnection.guessContentTypeFromName(key);
        return guess == null ? "application/octet-stream" : guess;
    }

    private static String friendly(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && !(t instanceof S3Exception)) t = t.getCause();
        if (t instanceof S3Exception s3) {
            String code = s3.awsErrorDetails() == null ? null : s3.awsErrorDetails().errorCode();
            if (s3.statusCode() == 403 || "AccessDenied".equals(code) || "InvalidAccessKeyId".equals(code) || "SignatureDoesNotMatch".equals(code)) {
                return "Access denied: check the access key, secret key and that the key may read and write this bucket (" + (code == null ? s3.statusCode() : code) + ").";
            }
            if ("NoSuchBucket".equals(code) || s3.statusCode() == 404) return "Bucket not found: check the bucket name, region and endpoint.";
            return (code == null ? "HTTP " + s3.statusCode() : code) + ": " + (s3.awsErrorDetails() == null ? s3.getMessage() : s3.awsErrorDetails().errorMessage());
        }
        String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        if (m.contains("UnknownHost") || t instanceof java.net.UnknownHostException) return "Could not reach the endpoint: check its address.";
        return m.length() > 300 ? m.substring(0, 300) : m;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
