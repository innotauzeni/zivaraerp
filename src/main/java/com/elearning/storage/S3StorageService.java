package com.elearning.storage;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Cloud storage for any S3-compatible service: AWS S3, Cloudflare R2, Backblaze B2, DigitalOcean Spaces, Wasabi,
 * Google Cloud Storage (HMAC keys), MinIO and others. Public assets (thumbnails, logos) are served from
 * {@code publicBaseUrl}; lesson videos through short-lived pre-signed URLs.
 */
public class S3StorageService implements StorageService, AutoCloseable {
    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(30);
    private static final Duration VIEW_URL_TTL = Duration.ofHours(2);

    /** Connection settings. Empty endpoint = AWS. */
    public record Settings(String label, String bucket, String region, String endpoint, String accessKey, String secretKey,
                           String publicBaseUrl, boolean pathStyle) {
    }

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;
    private final String publicBaseUrl;
    private final String label;

    public S3StorageService(Settings s) {
        if (isBlank(s.bucket())) throw new IllegalArgumentException("A bucket name is required");
        this.bucket = s.bucket().trim();
        this.label = isBlank(s.label()) ? "s3" : s.label();
        Region region = Region.of(isBlank(s.region()) ? "us-east-1" : s.region().trim());

        AwsCredentialsProvider credentials = (!isBlank(s.accessKey()) && !isBlank(s.secretKey()))
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create(s.accessKey().trim(), s.secretKey().trim()))
                : DefaultCredentialsProvider.builder().build();

        var clientBuilder = S3Client.builder().region(region).credentialsProvider(credentials);
        var presignerBuilder = S3Presigner.builder().region(region).credentialsProvider(credentials);
        if (!isBlank(s.endpoint())) {
            S3Configuration cfg = S3Configuration.builder().pathStyleAccessEnabled(s.pathStyle()).build();
            clientBuilder.endpointOverride(URI.create(s.endpoint().trim())).serviceConfiguration(cfg);
            presignerBuilder.endpointOverride(URI.create(s.endpoint().trim())).serviceConfiguration(cfg);
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();

        String base = s.publicBaseUrl();
        if (isBlank(base)) {
            base = isBlank(s.endpoint())
                    ? "https://" + bucket + ".s3." + region.id() + ".amazonaws.com"
                    : s.endpoint().trim().replaceAll("/+$", "") + "/" + bucket;
        }
        this.publicBaseUrl = base.trim().replaceAll("/+$", "");
    }

    @Override
    public String store(String folder, MultipartFile file, FileKind kind) {
        String key = folder + "/" + UUID.randomUUID() + kind.extensionFor(file.getContentType());
        try (InputStream in = file.getInputStream()) {
            put(key, in, file.getSize(), file.getContentType());
        } catch (IOException | RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not upload file to cloud storage");
        }
        return key;
    }

    @Override
    public void put(String key, InputStream in, long size, String contentType) throws IOException {
        try {
            client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build(),
                    RequestBody.fromInputStream(in, size));
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public void delete(String key) {
        if (key == null) return;
        try {
            client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public String publicUrl(String key) {
        return key == null ? null : publicBaseUrl + "/" + key;
    }

    @Override
    public String privateUrl(String key) {
        if (key == null) return null;
        return presigner.presignGetObject(GetObjectPresignRequest.builder()
                        .signatureDuration(VIEW_URL_TTL)
                        .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build())
                        .build())
                .url().toString();
    }

    @Override
    public Optional<DirectUpload> createDirectUpload(String folder, String contentType, FileKind kind) {
        String key = folder + "/" + UUID.randomUUID() + kind.extensionFor(contentType);
        PresignedPutObjectRequest presigned = presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(UPLOAD_URL_TTL)
                .putObjectRequest(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build())
                .build());
        return Optional.of(new DirectUpload(key, presigned.url().toString(), "PUT", contentType, presigned.expiration()));
    }

    @Override
    public InputStream open(String key) throws IOException {
        try {
            return client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (RuntimeException e) {
            throw new IOException("Could not read " + key, e);
        }
    }

    @Override
    public boolean exists(String key) {
        if (key == null) return false;
        try {
            client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) return false;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Cloud storage is unavailable");
        }
    }

    @Override
    public List<String> list(String prefix) throws IOException {
        try {
            return client.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix == null ? "" : prefix).build())
                    .contents().stream().map(S3Object::key).toList();
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public String describe() {
        return label + " · " + bucket;
    }

    @Override
    public void close() {
        try { client.close(); } catch (RuntimeException ignored) { }
        try { presigner.close(); } catch (RuntimeException ignored) { }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
