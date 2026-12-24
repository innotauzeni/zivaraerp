package com.elearning.storage;

import org.springframework.web.multipart.MultipartFile;

import java.util.Optional;

public interface StorageService {

    /** Uploads through the API server. Returns the storage key. */
    String store(String folder, MultipartFile file, FileKind kind);

    /** Deletes the object for a key. Missing keys are ignored. */
    void delete(String key);

    /** Permanent public URL (for public assets such as thumbnails). */
    String publicUrl(String key);

    /** Short-lived URL for protected content such as lesson videos. */
    String privateUrl(String key);

    /** Pre-signed browser-to-bucket upload. Empty when the backend doesn't support it (local disk). */
    Optional<DirectUpload> createDirectUpload(String folder, String contentType, FileKind kind);

    boolean exists(String key);
}
