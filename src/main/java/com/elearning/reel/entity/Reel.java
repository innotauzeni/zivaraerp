package com.elearning.reel.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A short vertical learning video (TikTok-style), optionally promoting a course. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "reels")
public class Reel extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @Column(length = 500)
    private String caption;

    @Column(name = "video_key", nullable = false, length = 255)
    private String videoKey;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(nullable = false)
    private long views;

    @Column(nullable = false)
    private long likes;
}
