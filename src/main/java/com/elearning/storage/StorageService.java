package com.elearning.storage;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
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

    /** Reads an object (e.g. the logo for PDFs). Throws when missing. */
    InputStream open(String key) throws IOException;

    /** Writes an object under an exact key (used when copying files between storages). */
    void put(String key, InputStream in, long size, String contentType) throws IOException;

    /** Every key under a prefix ("" = everything). */
    List<String> list(String prefix) throws IOException;

    /** Short human description, e.g. "Local disk (uploads)" or "s3 · my-bucket". */
    String describe();
}
