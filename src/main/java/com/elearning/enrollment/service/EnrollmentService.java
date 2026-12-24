package com.elearning.enrollment.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.dto.EnrollmentDtos.*;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.entity.LessonProgress;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.elearning.organization.entity.OrgSubscription;

@Service
@RequiredArgsConstructor
public class EnrollmentService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final LessonRepository lessonRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;
    private final StorageService storageService;
    private final AccessGranter granter;
    private final com.elearning.assessment.repository.AssessmentRepository assessmentRepository;
    private final com.elearning.assessment.repository.AttemptRepository attemptRepository;
    private final com.elearning.certificate.service.CertificateService certificates;
    private final com.elearning.organization.service.OrgSubscriptionService subscriptions;

    // ---------- student ----------

    /**
     * Self-enrollment: free courses, or paid courses included in an active subscription of one of the
     * user's organisations (uses one of its seats). Other paid courses must be bought.
     */
    @Transactional
    public EnrollmentResponse enroll(Long courseId, String email) {
        Course course = courseService.find(courseId);
        if (course.getStatus() != CourseStatus.PUBLISHED) {
            throw new ResourceNotFoundException("Course not found");
        }
        User user = findUser(email);
        if (course.getInstructor().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot enroll in your own course");
        }
        if (enrollmentRepository.hasActiveAccess(user.getId(), courseId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already enrolled");
        }
        if (course.getPrice().signum() <= 0) {
            return toResponse(granter.grant(user, course, EnrollmentSource.FREE, BigDecimal.ZERO, null, null).orElseThrow());
        }
        OrgSubscription sub = subscriptions.covering(user.getId(), course)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                        "This is a paid course: buy it, or ask your organisation for access"));
        subscriptions.requireSeat(sub, user.getId());
        return toResponse(granter.grant(user, course, EnrollmentSource.SUBSCRIPTION, BigDecimal.ZERO,
                sub.getOrganization(), sub).orElseThrow());
    }

    /** Free enrollments can be left; purchased ones need a refund (later). */
    @Transactional
    public void unenroll(Long courseId, String email) {
        Enrollment e = enrollmentRepository.findByUserEmailAndCourseId(email, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Not enrolled"));
        if (e.getSource() == EnrollmentSource.PURCHASE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Purchased courses must be refunded instead");
        }
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.EnrollmentRemoved, e.getId(), e.getOrganization() == null ? null : e.getOrganization().getId(),
                com.elearning.integration.webhook.WebhookDocuments.enrollment(e, null));
        enrollmentRepository.delete(e);
    }

    @Transactional(readOnly = true)
    public List<EnrollmentResponse> myLearning(String email) {
        List<Enrollment> enrollments = enrollmentRepository.findMyLearning(email);
        Map<Long, Progress> progress = progressFor(enrollments);
        return enrollments.stream().map(e -> toResponse(e, progress.get(e.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public EnrollmentStatus status(Long courseId, String email) {
        Optional<Enrollment> active = enrollmentRepository.findActiveByUserEmailAndCourseId(email, courseId);
        if (active.isPresent()) {
            return new EnrollmentStatus(true, toResponse(active.get()), null);
        }
        // tell the learner when their organisation's subscription already includes this course
        User user = findUser(email);
        String plan = subscriptions.covering(user.getId(), courseService.find(courseId))
                .map(sub -> sub.getOrganization().getName()).orElse(null);
        return new EnrollmentStatus(false, null, plan);
    }

    /** Saves the playback position and/or completion of a lesson for the enrolled student. */
    @Transactional
    public LessonProgressResponse updateProgress(Long lessonId, String email, ProgressRequest request) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        Long courseId = lesson.getSection().getCourse().getId();
        Enrollment enrollment = enrollmentRepository.findActiveByUserEmailAndCourseId(email, courseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course first"));

        // a quiz lesson is completed by passing its quiz, not by a button
        if (Boolean.TRUE.equals(request.completed()) && lesson.getType() == com.elearning.curriculum.entity.LessonType.QUIZ) {
            assessmentRepository.findByLessonId(lessonId).ifPresent(quiz -> {
                if (!attemptRepository.existsByAssessmentIdAndUserIdAndPassedTrue(quiz.getId(), enrollment.getUser().getId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pass the quiz to complete this lesson");
                }
            });
        }
        LessonProgress progress = progressRepository.findByEnrollmentIdAndLessonId(enrollment.getId(), lessonId)
                .orElseGet(() -> {
                    LessonProgress p = new LessonProgress();
                    p.setEnrollment(enrollment);
                    p.setLesson(lesson);
                    return p;
                });
        if (request.positionSeconds() != null) {
            progress.setPositionSeconds(request.positionSeconds());
        }
        boolean newlyCompleted = Boolean.TRUE.equals(request.completed()) && !progress.isCompleted();
        if (request.completed() != null && request.completed() != progress.isCompleted()) {
            progress.setCompleted(request.completed());
            progress.setCompletedAt(request.completed() ? LocalDateTime.now() : null);
        }
        progressRepository.saveAndFlush(progress);

        LocalDateTime now = LocalDateTime.now();
        enrollment.setLastAccessedAt(now);
        Progress course = progressOf(enrollment);
        if (course.totalLessons() > 0 && course.completedLessons() >= course.totalLessons()) {
            if (enrollment.getCompletedAt() == null) {
                enrollment.setCompletedAt(now);
                webhooks.publish(com.elearning.integration.webhook.WebhookEvent.EnrollmentCompleted, enrollment.getId(),
                        enrollment.getOrganization() == null ? null : enrollment.getOrganization().getId(), com.elearning.integration.webhook.WebhookDocuments.enrollment(enrollment, 100));
            }
            certificates.issueIfEligible(enrollment.getUser(), enrollment.getCourse()); // no-op until exams are passed
        } else {
            enrollment.setCompletedAt(null);
        }
        if (newlyCompleted) {
            webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonCompleted, progress.getId(), enrollment.getOrganization() == null ? null : enrollment.getOrganization().getId(),
                    new com.elearning.integration.webhook.WebhookDocuments.LessonProgressDocument(enrollment.getId(), enrollment.getUser().getId(), enrollment.getUser().getEmail(),
                            enrollment.getUser().getFullName(), courseId, enrollment.getCourse().getTitle(), lessonId, lesson.getTitle(),
                            course.percent(), progress.getCompletedAt()));
        }
        return new LessonProgressResponse(lessonId, progress.isCompleted(), progress.getPositionSeconds(),
                course, enrollment.getCompletedAt());
    }

    // ---------- instructor / admin ----------

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<StudentResponse> students(Long courseId, String email, String q,
                                                                          org.springframework.data.domain.Pageable pageable) {
        courseService.requireManageable(courseId, email);
        org.springframework.data.domain.Page<Enrollment> page =
                enrollmentRepository.pageByCourse(courseId, com.elearning.common.util.Paging.like(q), pageable);
        Map<Long, Progress> progress = progressFor(page.getContent());
        return page.map(e -> toStudent(e, progress.get(e.getId())));
    }

    /** Admin gives a user access to any course (e.g. scholarships, testing paid courses). */
    @Transactional
    public EnrollmentResponse grant(Long courseId, Long userId) {
        Course course = courseService.find(courseId);
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return toResponse(granter.grant(user, course, EnrollmentSource.GRANT, BigDecimal.ZERO, null, null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "User is already enrolled")));
    }

    // ---------- helpers ----------

    /** Progress of many enrollments in two queries (keyed by enrollment id). */
    public Map<Long, Progress> progressFor(List<Enrollment> enrollments) {
        if (enrollments.isEmpty()) return Map.of();
        Map<Long, Long> lessonsPerCourse = toMap(lessonRepository.countByCourseIds(
                enrollments.stream().map(e -> e.getCourse().getId()).distinct().toList()));
        Map<Long, Long> completed = toMap(progressRepository.countCompletedByEnrollmentIds(
                enrollments.stream().map(Enrollment::getId).toList()));
        Map<Long, Progress> result = new HashMap<>();
        for (Enrollment e : enrollments) {
            result.put(e.getId(), Progress.of(completed.getOrDefault(e.getId(), 0L),
                    lessonsPerCourse.getOrDefault(e.getCourse().getId(), 0L)));
        }
        return result;
    }

    public StudentResponse toStudent(Enrollment e, Progress progress) {
        return new StudentResponse(e.getUser().getId(), e.getUser().getFullName(), e.getUser().getEmail(),
                e.getSource(), e.getCreatedAt(), e.getLastAccessedAt(), e.getCompletedAt(), progress);
    }

    private Progress progressOf(Enrollment e) {
        return Progress.of(progressRepository.countByEnrollmentIdAndCompletedTrue(e.getId()),
                lessonRepository.countBySectionCourseId(e.getCourse().getId()));
    }

    private EnrollmentResponse toResponse(Enrollment e) {
        return toResponse(e, progressOf(e));
    }

    private EnrollmentResponse toResponse(Enrollment e, Progress progress) {
        Course c = e.getCourse();
        return new EnrollmentResponse(e.getId(),
                new CourseSummary(c.getId(), c.getTitle(), c.getSlug(), storageService.publicUrl(c.getThumbnailKey()),
                        c.getInstructor().getFullName()),
                e.getSource(), e.getPricePaid(), e.getCreatedAt(), e.getLastAccessedAt(), e.getCompletedAt(), progress);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put((Long) row[0], (Long) row[1]);
        }
        return map;
    }
}
