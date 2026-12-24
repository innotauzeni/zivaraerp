package com.elearning.announcement.service;

import com.elearning.announcement.entity.CourseAnnouncement;
import com.elearning.announcement.repository.CourseAnnouncementRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/** Course announcements: the instructor writes, every learner with access reads and is notified. */
@Service
@RequiredArgsConstructor
public class AnnouncementService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CourseAnnouncementRepository repository;
    private final CourseService courseService;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final NotificationService notifications;
    private final StorageService storageService;

    public record AnnouncementRequest(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 10000) String body) {
    }

    public record AnnouncementResponse(Long id, Long courseId, String title, String body, Long authorId, String authorName,
                                       String authorAvatarUrl, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    /** Readable by the course's managers and by learners with active access. */
    @Transactional(readOnly = true)
    public Page<AnnouncementResponse> list(Long courseId, String email, Pageable pageable) {
        Course course = courseService.find(courseId);
        if (!courseService.canManage(course, email)
                && enrollmentRepository.findActiveByUserEmailAndCourseId(email, courseId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to see its announcements");
        }
        return repository.findByCourseIdOrderByCreatedAtDescIdDesc(courseId, pageable).map(this::toResponse);
    }

    /** Posts and notifies every learner who currently has access. */
    @Transactional
    public AnnouncementResponse create(Long courseId, String email, AnnouncementRequest r) {
        Course course = courseService.requireManageable(courseId, email);
        User author = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        CourseAnnouncement a = new CourseAnnouncement();
        a.setCourse(course);
        a.setAuthor(author);
        a.setTitle(r.title().trim());
        a.setBody(r.body().trim());
        repository.save(a);
        notifications.notifyAll(enrollmentRepository.activeUserIds(courseId, LocalDateTime.now()), author.getId(),
                NotificationType.ANNOUNCEMENT, course.getTitle() + ": " + a.getTitle(), preview(a.getBody()),
                "/learn/" + courseId + "?tab=announcements");
        AnnouncementResponse out = toResponse(a);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.AnnouncementPosted, a.getId(), null, out);
        return out;
    }

    @Transactional
    public AnnouncementResponse update(Long id, String email, AnnouncementRequest r) {
        CourseAnnouncement a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        a.setTitle(r.title().trim());
        a.setBody(r.body().trim());
        return toResponse(a);
    }

    @Transactional
    public void delete(Long id, String email) {
        CourseAnnouncement a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        repository.delete(a);
    }

    private CourseAnnouncement find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
    }

    private static String preview(String body) {
        String flat = body.replaceAll("\\s+", " ").trim();
        return flat.length() <= 180 ? flat : flat.substring(0, 179) + "…";
    }

    private AnnouncementResponse toResponse(CourseAnnouncement a) {
        User u = a.getAuthor();
        return new AnnouncementResponse(a.getId(), a.getCourse().getId(), a.getTitle(), a.getBody(), u.getId(), u.getFullName(),
                storageService.publicUrl(u.getAvatarKey()), a.getCreatedAt(), a.getUpdatedAt());
    }
}
