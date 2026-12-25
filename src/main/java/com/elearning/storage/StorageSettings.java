package com.elearning.storage;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Where this school's files are kept (single row, id = 1). Provider DEFAULT = the platform's storage. */
@Entity
@Table(name = "storage_settings")
@Getter
@Setter
public class StorageSettings {
    @Id
    private Long id = 1L;
    @Column(nullable = false, length = 20)
    private String provider = "DEFAULT";
    private String preset;
    private String bucket;
    private String region;
    private String endpoint;
    private String accessKey;
    @Column(name = "secret_key_enc")
    private String secretKeyEnc;
    private String publicBaseUrl;
    @Column(nullable = false)
    private boolean pathStyle = true;
    private String keyPrefix;
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }
}
