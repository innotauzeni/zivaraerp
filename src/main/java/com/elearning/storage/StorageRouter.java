package com.elearning.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.elearning.integration.core.SecretBox;
import com.elearning.tenant.TenantContext;

/**
 * The storage every service uses. Sends each call to the current school's storage: its own cloud bucket when one is
 * configured (Admin → File storage), otherwise the platform's storage, with the school's files kept under
 * "tenants/{code}/" so schools never mix.
 */
@Service
@Primary
public class StorageRouter implements StorageService {
    private static final Logger log = LoggerFactory.getLogger(StorageRouter.class);

    /** Where calls go for one school: a storage plus a folder prefix for new files. */
    public record Route(StorageService delegate, String prefix, boolean own) {
    }

    private final StorageService platform;
    private final StorageSettingsRepository settings;
    private final SecretBox secrets;
    private final Map<String, Route> routes = new ConcurrentHashMap<>();

    public StorageRouter(StorageProperties props, StorageSettingsRepository settings, SecretBox secrets) {
        this.settings = settings;
        this.secrets = secrets;
        if ("s3".equalsIgnoreCase(props.type())) {
            StorageProperties.S3 s3 = props.s3();
            if (s3 == null || s3.bucket() == null || s3.bucket().isBlank()) {
                throw new IllegalStateException("app.storage.s3.bucket is required when app.storage.type=s3");
            }
            this.platform = new S3StorageService(new S3StorageService.Settings("Cloud storage", s3.bucket(), s3.region(), s3.endpoint(),
                    s3.accessKey(), s3.secretKey(), s3.publicBaseUrl(), true));
        } else {
            this.platform = new LocalStorageService(Path.of(props.dir() == null ? "uploads" : props.dir()));
        }
    }

    public StorageService platform() {
        return platform;
    }

    public Route route() {
        String code = TenantContext.code();
        Route r = routes.get(code);
        if (r != null) return r;
        try {
            r = build(settings.findById(1L).orElse(null));
            routes.put(code, r);
            return r;
        } catch (RuntimeException e) {
            log.debug("Storage settings not readable for {}: {}", code, e.getMessage());
            return platformRoute();
        }
    }

    /** Forget the cached route of the current school (after its settings change). */
    public void evict() {
        Route old = routes.remove(TenantContext.code());
        if (old != null && old.own() && old.delegate() instanceof S3StorageService s3) {
            // give in-flight requests a moment before closing the client
            Thread.ofVirtual().start(() -> {
                try { Thread.sleep(120_000); } catch (InterruptedException ignored) { }
                s3.close();
            });
        }
    }

    public Route platformRoute() {
        return new Route(platform, TenantContext.isDefault() ? "" : "tenants/" + TenantContext.code() + "/", false);
    }

    /** Builds a route from saved (or about-to-be-saved) settings. */
    public Route build(StorageSettings s) {
        if (s == null || !"S3".equals(s.getProvider())) return platformRoute();
        String secret = null;
        try { secret = secrets.decrypt(s.getSecretKeyEnc()); } catch (RuntimeException ignored) { }
        return new Route(new S3StorageService(new S3StorageService.Settings(label(s.getPreset()), s.getBucket(), s.getRegion(), s.getEndpoint(),
                s.getAccessKey(), secret, s.getPublicBaseUrl(), s.isPathStyle())), normalizePrefix(s.getKeyPrefix()), true);
    }

    public static String normalizePrefix(String p) {
        if (p == null) return "";
        String t = p.trim().replace('\\', '/').replaceAll("^/+", "").replaceAll("/+$", "");
        return t.isEmpty() ? "" : t + "/";
    }

    public static String label(String preset) {
        if (preset == null) return "S3";
        return switch (preset) {
            case "aws" -> "Amazon S3";
            case "r2" -> "Cloudflare R2";
            case "b2" -> "Backblaze B2";
            case "spaces" -> "DigitalOcean Spaces";
            case "wasabi" -> "Wasabi";
            case "gcs" -> "Google Cloud Storage";
            case "minio" -> "MinIO";
            default -> "S3-compatible";
        };
    }

    // ------------------------------------------------------------------ StorageService
    @Override
    public String store(String folder, MultipartFile file, FileKind kind) {
        Route r = route();
        return r.delegate().store(r.prefix() + folder, file, kind);
    }

    @Override
    public Optional<DirectUpload> createDirectUpload(String folder, String contentType, FileKind kind) {
        Route r = route();
        return r.delegate().createDirectUpload(r.prefix() + folder, contentType, kind);
    }

    @Override
    public void delete(String key) {
        route().delegate().delete(key);
    }

    @Override
    public String publicUrl(String key) {
        return route().delegate().publicUrl(key);
    }

    @Override
    public String privateUrl(String key) {
        return route().delegate().privateUrl(key);
    }

    @Override
    public boolean exists(String key) {
        return route().delegate().exists(key);
    }

    @Override
    public InputStream open(String key) throws IOException {
        return route().delegate().open(key);
    }

    @Override
    public void put(String key, InputStream in, long size, String contentType) throws IOException {
        route().delegate().put(key, in, size, contentType);
    }

    @Override
    public List<String> list(String prefix) throws IOException {
        return route().delegate().list(prefix);
    }

    @Override
    public String describe() {
        Route r = route();
        return r.delegate().describe() + (r.prefix().isEmpty() ? "" : " /" + r.prefix());
    }
}
