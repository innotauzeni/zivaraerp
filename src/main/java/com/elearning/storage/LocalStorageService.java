package com.elearning.storage;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** Storage on the server's own disk, served under /files/**. Simple, but files are not protected and not backed up. */
public class LocalStorageService implements StorageService {

    private final Path root;

    public LocalStorageService(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    @Override
    public String store(String folder, MultipartFile file, FileKind kind) {
        String key = folder + "/" + UUID.randomUUID() + kind.extensionFor(file.getContentType());
        try (InputStream in = file.getInputStream()) {
            put(key, in, file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store file");
        }
        return key;
    }

    @Override
    public void put(String key, InputStream in, long size, String contentType) throws IOException {
        Path target = resolve(key);
        if (target == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid storage path");
        Files.createDirectories(target.getParent());
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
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

    @Override
    public InputStream open(String key) throws IOException {
        Path target = resolve(key);
        if (target == null || !Files.isRegularFile(target)) throw new FileNotFoundException(key);
        return Files.newInputStream(target);
    }

    @Override
    public List<String> list(String prefix) throws IOException {
        Path start = prefix == null || prefix.isBlank() ? root : resolve(prefix);
        if (start == null || !Files.isDirectory(start)) return List.of();
        try (Stream<Path> files = Files.walk(start)) {
            return files.filter(Files::isRegularFile).map(p -> root.relativize(p).toString().replace('\\', '/')).sorted().toList();
        }
    }

    @Override
    public String describe() {
        return "Server disk (" + root.getFileName() + ")";
    }

    private Path resolve(String key) {
        if (key == null) return null;
        Path target = root.resolve(key).normalize();
        return target.startsWith(root) ? target : null;
    }
}
