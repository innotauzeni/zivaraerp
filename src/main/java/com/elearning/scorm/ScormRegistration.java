package com.elearning.scorm;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One learner's saved SCORM state (the cmi data model) for a lesson, so they can resume where they left off. */
@Entity
@Table(name = "scorm_registrations")
@Getter
@Setter
public class ScormRegistration {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "lesson_id", nullable = false)
    private Long lessonId;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "cmi_json", columnDefinition = "MEDIUMTEXT")
    private String cmiJson;
    private String status;
    private BigDecimal scoreRaw;
    private boolean completed;
    @Column(name = "registration_id", length = 36)
    private String registrationId;
    @Column(nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
