package com.elearning.qa.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A learner's question about a course, optionally tied to one lesson. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "lesson_questions")
public class LessonQuestion extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    private Lesson lesson;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 4000)
    private String body;

    @Column(name = "answer_count", nullable = false)
    private int answerCount;

    @Column(name = "instructor_answered", nullable = false)
    private boolean instructorAnswered;

    @Column(nullable = false)
    private boolean resolved;
}
