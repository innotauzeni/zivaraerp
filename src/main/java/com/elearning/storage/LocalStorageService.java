package com.elearning.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;

/** Development storage on local disk, served under /files/**. Not for production: nothing is protected. */
@Service
@ConditionalOnProperty(prefix = "app.storage", name = "type", havingValue = "local", matchIfMissing = true)
public class LocalStorageService implements StorageService {

    private final Path root;

    public LocalStorageService(StorageProperties props) {
        this.root = Path.of(props.dir()).toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    @Override
    public String store(String folder, MultipartFile file, FileKind kind) {
        String key = folder + "/" + UUID.randomUUID() + kind.extensionFor(file.getContentType());
        Path target = resolve(key);
        if (target == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid storage path");
        }
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store file");
        }
        return key;
    }

    @Override
    public void delete(String key) {
        Path target = resolve(key);
        if (target == null) return;
        try {
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
        }
    }

    @Override
    public String publicUrl(String key) {
        return key == null ? null : "/files/" + key;
    }

    @Override
    public String privateUrl(String key) {
        return publicUrl(key);
    }

    @Override
    public Optional<DirectUpload> createDirectUpload(String folder, String contentType, FileKind kind) {
        return Optional.empty();
    }

    @Override
    public boolean exists(String key) {
        Path target = resolve(key);
        return target != null && Files.isRegularFile(target);
    }

    private Path resolve(String key) {
        if (key == null) return null;
        Path target = root.resolve(key).normalize();
        return target.startsWith(root) ? target : null;
    }
}
