package com.elearning.integration.connector;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Where another system lives and how to sign in to it. Secrets are stored encrypted. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "integration_connections")
public class IntegrationConnection extends BaseEntity {
    public enum AuthType { NONE, API_KEY_HEADER, API_KEY_QUERY, BEARER, BASIC }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "base_url", nullable = false, length = 1000)
    private String baseUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_type", nullable = false, length = 30)
    private AuthType authType = AuthType.NONE;

    /** Header or query-string name for API keys (e.g. X-API-Key, api_key). */
    @Column(name = "auth_key_name", length = 150)
    private String authKeyName;

    @Column(name = "auth_username", length = 200)
    private String authUsername;

    @Column(name = "auth_secret_enc", length = 2000)
    private String authSecretEnc;

    /** JSON object of headers sent on every call. */
    @Column(name = "default_headers", columnDefinition = "TEXT")
    private String defaultHeaders;

    @Column(nullable = false)
    private boolean active = true;
}
