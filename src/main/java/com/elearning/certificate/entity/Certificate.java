package com.elearning.certificate.entity;

import com.elearning.course.entity.Course;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Proof of completion. Names/titles are copied at issue time so the certificate never changes. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "certificates", uniqueConstraints = {
        @UniqueConstraint(name = "uk_certificates_code", columnNames = "code"),
        @UniqueConstraint(name = "uk_certificates_user_course", columnNames = {"user_id", "course_id"})})
public class Certificate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public verification code, e.g. "K7QF-2MXA-9PDT". */
    @Column(nullable = false, length = 20)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "learner_name", nullable = false, length = 100)
    private String learnerName;

    @Column(name = "course_title", nullable = false, length = 150)
    private String courseTitle;

    @Column(name = "instructor_name", nullable = false, length = 100)
    private String instructorName;

    /** Best final-exam score when the course has an exam. */
    @Column(name = "exam_percent")
    private Integer examPercent;

    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt = LocalDateTime.now();
}
