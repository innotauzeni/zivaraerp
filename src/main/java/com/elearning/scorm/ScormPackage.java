package com.elearning.scorm;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An uploaded SCORM package: where its files are and which file starts it. */
@Entity
@Table(name = "scorm_packages")
@Getter
@Setter
public class ScormPackage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "lesson_id", nullable = false)
    private Long lessonId;
    @Column(nullable = false, length = 10)
    private String version;
    private String title;
    @Column(nullable = false, length = 500)
    private String entryHref;
    @Column(nullable = false)
    private String baseKey;
    private int fileCount;
    private long sizeBytes;
    /** xAPI / cmi5: the activity (or AU) id the package reports against. */
    private String activityId;
    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
