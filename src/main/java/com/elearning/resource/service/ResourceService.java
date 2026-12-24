package com.elearning.resource.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.resource.entity.LessonResource;
import com.elearning.resource.repository.LessonResourceRepository;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Downloadable files attached to lessons. Learners get a short-lived link only when they can open the lesson. */
@Service
@RequiredArgsConstructor
public class ResourceService {
    private static final long MAX_BYTES = 50L * 1024 * 1024;

    private final LessonResourceRepository resourceRepository;
    private final LessonRepository lessonRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseService courseService;
    private final StorageService storageService;

    public record ResourceView(Long id, Long lessonId, String title, String fileName, String contentType, long sizeBytes,
                               LocalDateTime createdAt) {
        public static ResourceView from(LessonResource r) {
            return new ResourceView(r.getId(), r.getLesson().getId(), r.getTitle(), r.getFileName(), r.getContentType(),
                    r.getSizeBytes(), r.getCreatedAt());
        }
    }

    public record DownloadLink(String url, String fileName) {
    }

    @Transactional
    public ResourceView upload(Long lessonId, String email, MultipartFile file, String title) {
        Lesson lesson = lessonRepository.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        courseService.requireManageable(lesson.getSection().getCourse().getId(), email);
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Files must be 50MB or smaller");
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename().replaceAll("[\\\\/]", "_");
        LessonResource r = new LessonResource();
        r.setLesson(lesson);
        r.setTitle(title == null || title.isBlank() ? original.replaceAll("\\.[^.]+$", "") : title.trim());
        r.setFileKey(storageService.store("lesson-resources/" + lessonId, file, FileKind.DOCUMENT));
        r.setFileName(original.length() > 255 ? original.substring(original.length() - 255) : original);
        r.setContentType(file.getContentType());
        r.setSizeBytes(file.getSize());
        return ResourceView.from(resourceRepository.save(r));
    }

    @Transactional
    public void delete(Long resourceId, String email) {
        LessonResource r = find(resourceId);
        courseService.requireManageable(r.getLesson().getSection().getCourse().getId(), email);
        String key = r.getFileKey();
        resourceRepository.delete(r);
        TransactionUtils.afterCommit(() -> storageService.delete(key));
    }

    /** Signed (cloud) or local link, for learners who can open the lesson and for course managers. */
    @Transactional(readOnly = true)
    public DownloadLink link(Long resourceId, String emailOrNull) {
        LessonResource r = find(resourceId);
        Lesson lesson = r.getLesson();
        Course course = lesson.getSection().getCourse();
        boolean allowed = lesson.isPreview()
                || (emailOrNull != null && (courseService.canManage(course, emailOrNull)
                || enrollmentRepository.findActiveByUserEmailAndCourseId(emailOrNull, course.getId()).isPresent()));
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to download this file");
        return new DownloadLink(storageService.privateUrl(r.getFileKey()), r.getFileName());
    }

    /** Resources of many lessons at once (curriculum). */
    @Transactional(readOnly = true)
    public Map<Long, List<ResourceView>> forLessons(Collection<Long> lessonIds) {
        if (lessonIds.isEmpty()) return Map.of();
        return resourceRepository.findByLessonIds(lessonIds).stream().map(ResourceView::from)
                .collect(Collectors.groupingBy(ResourceView::lessonId));
    }

    private LessonResource find(Long id) {
        return resourceRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("File not found"));
    }
}
