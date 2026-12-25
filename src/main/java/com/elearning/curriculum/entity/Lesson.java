package com.elearning.curriculum.entity;

import com.elearning.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "lessons")
public class Lesson extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "section_id", nullable = false)
    private CourseSection section;

    @Column(nullable = false, length = 150)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LessonType type = LessonType.VIDEO;

    /** Article body (Markdown/HTML) or notes shown under a video. */
    @Column(columnDefinition = "TEXT")
    private String content;

    /** Storage key of the lesson video (served via short-lived signed URLs). */
    @Column(name = "video_key", length = 255)
    private String videoKey;

    /** Storage key of the WebVTT subtitles for the video. */
    @Column(name = "captions_key", length = 255)
    private String captionsKey;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    /** Free preview lessons are playable without enrolling. */
    @Column(nullable = false)
    private boolean preview;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
