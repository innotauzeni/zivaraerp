package com.elearning.integration.connector;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One execution of a flow: the request sent, the response, and how many records worked. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "integration_runs")
public class IntegrationRun {
    public enum Trigger { EVENT, SCHEDULE, MANUAL, TEST }

    public enum Status { SUCCESS, PARTIAL, FAILED, SKIPPED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "flow_id", nullable = false)
    private IntegrationFlow flow;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private Trigger triggerType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "request_method", length = 10)
    private String requestMethod;

    @Column(name = "request_url", length = 2000)
    private String requestUrl;

    @Column(name = "request_body", columnDefinition = "MEDIUMTEXT")
    private String requestBody;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_body", columnDefinition = "MEDIUMTEXT")
    private String responseBody;

    @Column(name = "records_total", nullable = false)
    private int recordsTotal;

    @Column(name = "records_ok", nullable = false)
    private int recordsOk;

    @Column(name = "records_failed", nullable = false)
    private int recordsFailed;

    @Column(length = 2000)
    private String error;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
