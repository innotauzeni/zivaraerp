package com.elearning.planning;

import java.util.ArrayList;
import java.util.List;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A term's scheme of work for one subject and class: week-by-week topics, objectives, methods, media and evaluation. */
@Entity
@Table(name = "schemes_of_work")
@Getter
@Setter
public class SchemeOfWork extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id")
    private User teacher;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;
    private String schoolName;
    @Column(nullable = false)
    private String subject;
    private String classLevel;
    private String className;
    private int term;
    private int year;
    @Column(columnDefinition = "TEXT")
    private String aims;
    @OneToMany(mappedBy = "scheme", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder, weekNo")
    private List<SchemeWeek> weeks = new ArrayList<>();
}
