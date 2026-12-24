package com.elearning.integration.webhook;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One event sent (or being retried) to one endpoint, with the last response. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "webhook_deliveries")
public class WebhookDelivery extends BaseEntity {
    public enum Status { PENDING, SUCCESS, RETRYING, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "endpoint_id", nullable = false)
    private WebhookEndpoint endpoint;

    @Column(name = "event_type", nullable = false, length = 80)
    private String eventType;

    @Column(name = "document_type", nullable = false, length = 40)
    private String documentType;

    @Column(name = "document_id", length = 64)
    private String documentId;

    @Column(name = "company_id")
    private Long companyId;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_body", columnDefinition = "TEXT")
    private String responseBody;

    @Column(length = 1000)
    private String error;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;
}
