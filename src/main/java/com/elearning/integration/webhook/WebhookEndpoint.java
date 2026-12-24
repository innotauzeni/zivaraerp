package com.elearning.integration.webhook;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A URL that receives one event type (or every event with "*"), signed with its own secret. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "webhook_endpoints")
public class WebhookEndpoint extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 1000)
    private String url;

    @Column(name = "event_type", nullable = false, length = 80)
    private String eventType;

    /** Only events of this organisation; null = every event. */
    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "secret_enc", nullable = false, length = 500)
    private String secretEnc;

    @Column(name = "custom_headers", columnDefinition = "TEXT")
    private String customHeaders;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "last_delivery_at")
    private LocalDateTime lastDeliveryAt;

    @Column(name = "last_status", length = 20)
    private String lastStatus;
}
