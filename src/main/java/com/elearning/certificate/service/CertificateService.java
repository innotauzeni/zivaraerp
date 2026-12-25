package com.elearning.certificate.service;

import com.elearning.assessment.entity.Assessment;
import com.elearning.assessment.entity.AssessmentType;
import com.elearning.assessment.repository.AssessmentRepository;
import com.elearning.assessment.repository.AttemptRepository;
import com.elearning.certificate.entity.Certificate;
import com.elearning.certificate.repository.CertificateRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.repository.CourseRepository;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Certificates: earned by completing every lesson and passing each published final exam. */
@Service
@RequiredArgsConstructor
public class CertificateService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CertificateRepository certificateRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final LessonRepository lessonRepository;
    private final AssessmentRepository assessmentRepository;
    private final AttemptRepository attemptRepository;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final CertificatePdf pdf;
    private final com.elearning.settings.SiteSettingsService siteSettings;
    private final com.elearning.notification.service.NotificationService notifications;

    @Value("${app.public-url:http://localhost:4300}")
    private String publicUrl;

    public record CertificateView(String code, String learnerName, String courseTitle, String instructorName,
                                  Integer examPercent, LocalDateTime issuedAt, Long courseId, String verifyUrl) {
    }

    /** What is still missing for the certificate (shown in the course player). */
    public record CertificateStatus(boolean earned, CertificateView certificate, int lessonsRemaining,
                                    List<String> examsToPass) {
    }

    /** Issues the certificate when the learner qualifies; returns the existing one if already issued. */
    @Transactional
    public Optional<Certificate> issueIfEligible(User user, Course course) {
        Optional<Certificate> existing = certificateRepository.findByUserIdAndCourseId(user.getId(), course.getId());
        if (existing.isPresent()) return existing;
        CertificateStatus status = statusOf(user, course);
        if (status.lessonsRemaining() > 0 || !status.examsToPass().isEmpty()) return Optional.empty();

        Integer examPercent = assessmentRepository.findByCourseIdAndTypeAndPublishedTrue(course.getId(), AssessmentType.EXAM).stream()
                .map(a -> attemptRepository.bestPercent(a.getId(), user.getId()))
                .filter(p -> p != null).max(Integer::compareTo).orElse(null);
        Certificate c = new Certificate();
        c.setCode(newCode());
        c.setUser(user);
        c.setCourse(course);
        c.setLearnerName(user.getFullName());
        c.setCourseTitle(course.getTitle());
        c.setInstructorName(course.getInstructor().getFullName());
        c.setExamPercent(examPercent);
        Certificate saved = certificateRepository.save(c);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CertificateIssued, saved.getId(), null, view(saved));
        notifications.notify(user, com.elearning.notification.entity.NotificationType.CERTIFICATE, "Certificate earned: " + course.getTitle(),
                "Congratulations! Download or share it from your certificates.", "/certificates");
        return Optional.of(saved);
    }

    @Transactional(readOnly = true)
    public CertificateStatus status(Long courseId, String email) {
        return statusOf(user(email), course(courseId));
    }

    /** Explicit "claim" (e.g. after an instructor added an exam later); 400 explains what is missing. */
    @Transactional
    public CertificateView claim(Long courseId, String email) {
        User u = user(email);
        Course course = course(courseId);
        return issueIfEligible(u, course).map(this::view).orElseThrow(() -> {
            CertificateStatus s = statusOf(u, course);
            String why = s.lessonsRemaining() > 0 ? s.lessonsRemaining() + " lesson(s) left to complete"
                    : "Pass the final exam: " + String.join(", ", s.examsToPass());
            return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not yet: " + why);
        });
    }

    @Transactional(readOnly = true)
    public List<CertificateView> mine(String email) {
        return certificateRepository.findByUserIdOrderByIssuedAtDesc(user(email).getId()).stream().map(this::view).toList();
    }

    /** Public verification. */
    @Transactional(readOnly = true)
    public CertificateView verify(String code) {
        return view(find(code));
    }

    @Transactional(readOnly = true)
    public byte[] pdf(String code) {
        Certificate c = find(code);
        return pdf.render(c, verifyUrl(c.getCode()));
    }

    // ---------- helpers ----------

    private CertificateStatus statusOf(User user, Course course) {
        Optional<Certificate> existing = certificateRepository.findByUserIdAndCourseId(user.getId(), course.getId());
        if (existing.isPresent()) return new CertificateStatus(true, view(existing.get()), 0, List.of());

        Optional<Enrollment> enrollment = enrollmentRepository.findActiveByUserEmailAndCourseId(user.getEmail(), course.getId());
        long total = lessonRepository.countBySectionCourseId(course.getId());
        long done = enrollment.map(e -> progressRepository.countByEnrollmentIdAndCompletedTrue(e.getId())).orElse(0L);
        int remaining = enrollment.isEmpty() ? (int) Math.max(total, 1) : (int) Math.max(0, total - done);

        List<String> exams = new ArrayList<>();
        for (Assessment a : assessmentRepository.findByCourseIdAndTypeAndPublishedTrue(course.getId(), AssessmentType.EXAM)) {
            if (!attemptRepository.existsByAssessmentIdAndUserIdAndPassedTrue(a.getId(), user.getId())) exams.add(a.getTitle());
        }
        return new CertificateStatus(false, null, remaining, exams);
    }

    private CertificateView view(Certificate c) {
        return new CertificateView(c.getCode(), c.getLearnerName(), c.getCourseTitle(), c.getInstructorName(),
                c.getExamPercent(), c.getIssuedAt(), c.getCourse().getId(), verifyUrl(c.getCode()));
    }

    private String verifyUrl(String code) {
        return siteSettings.get().link("/verify/" + code);
    }

    private String newCode() {
        String code;
        do {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                if (i > 0 && i % 4 == 0) sb.append('-');
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            code = sb.toString();
        } while (certificateRepository.existsByCode(code));
        return code;
    }

    private Certificate find(String code) {
        return certificateRepository.findByCode(code.trim().toUpperCase())
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found"));
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Course course(Long id) {
        return courseRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Course not found"));
    }
}
