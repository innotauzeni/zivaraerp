package com.elearning.integration.connector;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A no-code integration. PUSH: when {@code eventType} happens, call the other system with mapped fields.
 * PULL: every {@code scheduleMinutes} (or on demand) fetch records and create/update data here.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "integration_flows")
public class IntegrationFlow extends BaseEntity {
    public enum Direction { PUSH, PULL }

    /** What is sent in a PUSH: mapped fields, the whole envelope, only the document, or nothing. */
    public enum BodyMode { MAPPED, ENVELOPE, DOCUMENT, NONE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "connection_id", nullable = false)
    private IntegrationConnection connection;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Direction direction;

    @Column(name = "event_type", length = 80)
    private String eventType;

    @Column(name = "http_method", nullable = false, length = 10)
    private String httpMethod = "POST";

    /** Relative to the connection's base URL; may contain {{placeholders}}. */
    @Column(length = 1000)
    private String path;

    @Enumerated(EnumType.STRING)
    @Column(name = "body_mode", nullable = false, length = 20)
    private BodyMode bodyMode = BodyMode.MAPPED;

    /** JSON array of {@link MappingEngine.Rule}. */
    @Column(columnDefinition = "TEXT")
    private String mapping;

    @Column(name = "filter_field", length = 200)
    private String filterField;

    @Column(name = "filter_value", length = 500)
    private String filterValue;

    /** PULL: where the list of records sits in the response (e.g. data.items); blank = the whole response. */
    @Column(name = "records_path", length = 300)
    private String recordsPath;

    /** PULL: what each record becomes here (see {@link PullTargets.Target}). */
    @Column(name = "target_entity", length = 40)
    private String targetEntity;

    @Column(name = "schedule_minutes")
    private Integer scheduleMinutes;

    @Column(name = "sample_json", columnDefinition = "MEDIUMTEXT")
    private String sampleJson;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "last_run_at")
    private LocalDateTime lastRunAt;

    @Column(name = "last_status", length = 20)
    private String lastStatus;

    @Column(name = "next_run_at")
    private LocalDateTime nextRunAt;
}
