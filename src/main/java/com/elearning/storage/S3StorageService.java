package com.elearning.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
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
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Cloud storage for any S3-compatible service (AWS S3, Cloudflare R2, DigitalOcean Spaces, MinIO).
 * Thumbnails are served from {@code publicBaseUrl}; lesson videos are served through short-lived pre-signed URLs,
 * so only the course-thumbnails/ prefix needs to be publicly readable.
 */
@Service
@ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = "s3")
public class S3StorageService implements StorageService {
    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(30);
    private static final Duration VIEW_URL_TTL = Duration.ofHours(2);

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;
    private final String publicBaseUrl;

    public S3StorageService(StorageProperties props) {
        StorageProperties.S3 s3 = props.s3();
        if (s3 == null || isBlank(s3.bucket())) {
            throw new IllegalStateException("app.storage.s3.bucket is required when app.storage.type=s3");
        }
        this.bucket = s3.bucket();
        Region region = Region.of(isBlank(s3.region()) ? "us-east-1" : s3.region());

        AwsCredentialsProvider credentials = (!isBlank(s3.accessKey()) && !isBlank(s3.secretKey()))
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create(s3.accessKey(), s3.secretKey()))
                : DefaultCredentialsProvider.builder().build();

        var clientBuilder = S3Client.builder().region(region).credentialsProvider(credentials);
        var presignerBuilder = S3Presigner.builder().region(region).credentialsProvider(credentials);
        if (!isBlank(s3.endpoint())) {
            S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();
            clientBuilder.endpointOverride(URI.create(s3.endpoint())).serviceConfiguration(pathStyle);
            presignerBuilder.endpointOverride(URI.create(s3.endpoint())).serviceConfiguration(pathStyle);
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();

        String base = s3.publicBaseUrl();
        if (isBlank(base)) {
            base = isBlank(s3.endpoint())
                    ? "https://" + bucket + ".s3." + region.id() + ".amazonaws.com"
                    : s3.endpoint().replaceAll("/+$", "") + "/" + bucket;
        }
        this.publicBaseUrl = base.replaceAll("/+$", "");
    }

    @Override
    public String store(String folder, MultipartFile file, FileKind kind) {
        String key = folder + "/" + UUID.randomUUID() + kind.extensionFor(file.getContentType());
        try {
            client.putObject(
                    PutObjectRequest.builder().bucket(bucket).key(key).contentType(file.getContentType()).build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize()));
        } catch (IOException | RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not upload file to cloud storage");
        }
        return key;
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
        return Optional.of(new DirectUpload(key, presigned.url().toString(), "PUT", contentType,
                presigned.expiration()));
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

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
