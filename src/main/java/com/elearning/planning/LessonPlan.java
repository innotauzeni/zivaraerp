package com.elearning.planning;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A Detailed Lesson Plan (DLP) in the format used in Zimbabwean schools. */
@Entity
@Table(name = "lesson_plans")
@Getter
@Setter
public class LessonPlan extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id")
    private User teacher;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scheme_id")
    private SchemeOfWork scheme;
    private Integer schemeWeek;
    private String schoolName;
    @Column(nullable = false)
    private String subject;
    private String classLevel;
    private String className;
    private LocalDate lessonDate;
    private String startTime;
    private Integer durationMinutes;
    private Integer learnersCount;
    @Column(nullable = false)
    private String topic;
    private String subTopic;
    @Column(columnDefinition = "TEXT") private String objectives;
    @Column(columnDefinition = "TEXT") private String competences;
    @Column(name = "values_text", columnDefinition = "TEXT") private String values;
    @Column(columnDefinition = "TEXT") private String assumedKnowledge;
    @Column(columnDefinition = "TEXT") private String media;
    @Column(name = "refs", columnDefinition = "TEXT") private String references;
    @Column(columnDefinition = "TEXT") private String methods;
    @Column(name = "steps_json", columnDefinition = "MEDIUMTEXT") private String stepsJson;
    @Column(columnDefinition = "TEXT") private String assessment;
    @Column(columnDefinition = "TEXT") private String homework;
    @Column(columnDefinition = "TEXT") private String evaluation;
    @Column(nullable = false, length = 20) private String status = "DRAFT";
    @Column(columnDefinition = "TEXT") private String supervisorComment;
    private String checkedBy;
    private LocalDateTime checkedAt;
}
