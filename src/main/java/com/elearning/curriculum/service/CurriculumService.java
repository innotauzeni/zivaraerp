package com.elearning.curriculum.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.dto.CurriculumDtos.*;
import com.elearning.curriculum.entity.CourseSection;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.CourseSectionRepository;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.LessonProgress;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.storage.DirectUpload;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CurriculumService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CourseSectionRepository sectionRepository;
    private final LessonRepository lessonRepository;
    private final CourseService courseService;
    private final StorageService storageService;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final com.elearning.resource.service.ResourceService resourceService;
    private final com.elearning.resource.repository.LessonResourceRepository resourceRepository;
    private final com.elearning.assessment.repository.AssessmentRepository assessmentRepository;

    // ---------- read ----------

    /**
     * Published courses: anyone sees the outline; videos/content for free previews, enrolled students
     * and course managers. Unpublished courses: managers, plus students who enrolled before it was unpublished.
     */
    @Transactional(readOnly = true)
    public CurriculumResponse get(Long courseId, String emailOrNull) {
        Course course = courseService.find(courseId);
        boolean manager = courseService.canManage(course, emailOrNull);
        Enrollment enrollment = emailOrNull == null ? null
                : enrollmentRepository.findActiveByUserEmailAndCourseId(emailOrNull, courseId).orElse(null);
        boolean enrolled = enrollment != null;
        if (course.getStatus() != CourseStatus.PUBLISHED && !manager && !enrolled) {
            throw new ResourceNotFoundException("Course not found");
        }

        Map<Long, LessonProgress> progress = !enrolled ? Map.of()
                : progressRepository.findByEnrollmentId(enrollment.getId()).stream()
                        .collect(Collectors.toMap(p -> p.getLesson().getId(), p -> p));

        List<Lesson> allLessons = lessonRepository.findByCourseId(courseId);
        List<Long> lessonIds = allLessons.stream().map(Lesson::getId).toList();
        Map<Long, List<com.elearning.resource.service.ResourceService.ResourceView>> files = resourceService.forLessons(lessonIds);
        Map<Long, Long> quizzes = lessonIds.isEmpty() ? Map.of() : assessmentRepository.findByLessonIds(lessonIds).stream()
                .collect(Collectors.toMap(a -> a.getLesson().getId(), a -> a.getId()));
        Map<Long, List<Lesson>> lessonsBySection = allLessons.stream()
                .collect(Collectors.groupingBy(l -> l.getSection().getId()));

        List<SectionResponse> sections = sectionRepository.findByCourseIdOrderBySortOrderAsc(courseId).stream()
                .map(s -> {
                    List<LessonResponse> lessons = lessonsBySection.getOrDefault(s.getId(), List.of()).stream()
                            .map(l -> toLesson(l, manager || enrolled || l.isPreview(),
                                    enrolled, progress.get(l.getId()), files.getOrDefault(l.getId(), List.of()), quizzes.get(l.getId())))
                            .toList();
                    int duration = lessons.stream().mapToInt(LessonResponse::durationSeconds).sum();
                    return new SectionResponse(s.getId(), s.getTitle(), s.getSortOrder(), lessons.size(), duration, lessons);
                })
                .toList();

        int lessonCount = sections.stream().mapToInt(SectionResponse::lessonCount).sum();
        Integer completed = null;
        Integer percent = null;
        if (enrolled) {
            completed = (int) sections.stream().flatMap(s -> s.lessons().stream())
                    .filter(l -> Boolean.TRUE.equals(l.completed())).count();
            percent = lessonCount == 0 ? 0 : completed * 100 / lessonCount;
        }
        return new CurriculumResponse(courseId, enrolled, sections.size(), lessonCount,
                sections.stream().mapToInt(SectionResponse::durationSeconds).sum(),
                completed, percent, sections);
    }

    // ---------- sections ----------

    @Transactional
    public SectionResponse addSection(Long courseId, String email, SectionRequest request) {
        Course course = courseService.requireManageable(courseId, email);
        CourseSection section = new CourseSection();
        section.setCourse(course);
        section.setTitle(request.title().trim());
        section.setSortOrder(sectionRepository.maxSortOrder(courseId) + 1);
        section = sectionRepository.save(section);
        return new SectionResponse(section.getId(), section.getTitle(), section.getSortOrder(), 0, 0, List.of());
    }

    @Transactional
    public SectionResponse updateSection(Long sectionId, String email, SectionRequest request) {
        CourseSection section = findManagedSection(sectionId, email);
        section.setTitle(request.title().trim());
        List<LessonResponse> lessons = lessonRepository.findBySectionIdOrderBySortOrderAsc(sectionId).stream()
                .map(l -> toLesson(l, true)).toList();
        return new SectionResponse(section.getId(), section.getTitle(), section.getSortOrder(), lessons.size(),
                lessons.stream().mapToInt(LessonResponse::durationSeconds).sum(), lessons);
    }

    @Transactional
    public void deleteSection(Long sectionId, String email) {
        CourseSection section = findManagedSection(sectionId, email);
        List<String> keys = new java.util.ArrayList<>(lessonRepository.findVideoKeysBySectionId(sectionId));
        keys.addAll(resourceRepository.fileKeysBySection(sectionId));
        sectionRepository.delete(section); // lessons removed by ON DELETE CASCADE
        TransactionUtils.afterCommit(() -> keys.forEach(storageService::delete));
    }

    @Transactional
    public void reorderSections(Long courseId, String email, List<Long> ids) {
        courseService.requireManageable(courseId, email);
        applyOrder(sectionRepository.findByCourseIdOrderBySortOrderAsc(courseId), ids,
                CourseSection::getId, CourseSection::setSortOrder);
    }

    // ---------- lessons ----------

    @Transactional
    public LessonResponse addLesson(Long sectionId, String email, LessonRequest request) {
        CourseSection section = findManagedSection(sectionId, email);
        Lesson lesson = new Lesson();
        lesson.setSection(section);
        applyLesson(lesson, request);
        lesson.setSortOrder(lessonRepository.maxSortOrder(sectionId) + 1);
        LessonResponse out = toLesson(lessonRepository.save(lesson), true);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonCreated, out.id(), null, out);
        return out;
    }

    @Transactional
    public LessonResponse updateLesson(Long lessonId, String email, LessonRequest request) {
        Lesson lesson = findManagedLesson(lessonId, email);
        applyLesson(lesson, request);
        LessonResponse out = toLesson(lesson, true);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonUpdated, out.id(), null, out);
        return out;
    }

    @Transactional
    public void deleteLesson(Long lessonId, String email) {
        Lesson lesson = findManagedLesson(lessonId, email);
        String video = lesson.getVideoKey();
        String captions = lesson.getCaptionsKey();
        List<String> files = resourceRepository.fileKeysByLesson(lessonId);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonDeleted, lesson.getId(), null, com.elearning.integration.webhook.WebhookDocuments.deleted(lesson.getId(), lesson.getTitle()));
        lessonRepository.delete(lesson);
        TransactionUtils.afterCommit(() -> { storageService.delete(video); storageService.delete(captions); files.forEach(storageService::delete); });
    }

    @Transactional
    public void reorderLessons(Long sectionId, String email, List<Long> ids) {
        findManagedSection(sectionId, email);
        applyOrder(lessonRepository.findBySectionIdOrderBySortOrderAsc(sectionId), ids,
                Lesson::getId, Lesson::setSortOrder);
    }

    // ---------- lesson video ----------

    /** Upload through the API (works with local and cloud storage; limited by multipart max size). */
    @Transactional
    public LessonResponse uploadVideo(Long lessonId, String email, MultipartFile file, Integer durationSeconds) {
        Lesson lesson = findManagedLesson(lessonId, email);
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        }
        setVideo(lesson, storageService.store(videoFolder(lessonId), file, FileKind.VIDEO), durationSeconds);
        LessonResponse out = toLesson(lesson, true);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonUpdated, out.id(), null, out);
        return out;
    }

    /** Step 1 of a direct browser-to-cloud upload: returns a pre-signed PUT URL. */
    @Transactional(readOnly = true)
    public DirectUpload createVideoUpload(Long lessonId, String email, VideoUploadRequest request) {
        findManagedLesson(lessonId, email);
        return storageService.createDirectUpload(videoFolder(lessonId), request.contentType(), FileKind.VIDEO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Direct upload needs cloud storage (STORAGE_TYPE=s3); use POST /lessons/{id}/video instead"));
    }

    /** Step 2: after the browser PUT succeeds, attach the uploaded object to the lesson. */
    @Transactional
    public LessonResponse confirmVideo(Long lessonId, String email, VideoConfirmRequest request) {
        Lesson lesson = findManagedLesson(lessonId, email);
        String key = request.key().trim();
        if (!key.startsWith(videoFolder(lessonId) + "/") || key.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Key does not belong to this lesson");
        }
        if (!storageService.exists(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file not found in storage");
        }
        setVideo(lesson, key, request.durationSeconds());
        LessonResponse out = toLesson(lesson, true);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonUpdated, out.id(), null, out);
        return out;
    }

    /** Uploads (or replaces) the WebVTT subtitles of a lesson video. */
    @Transactional
    public LessonResponse uploadCaptions(Long lessonId, String email, MultipartFile file) {
        Lesson lesson = findManagedLesson(lessonId, email);
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        if (file.getSize() > 2 * 1024 * 1024) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Subtitles must be 2 MB or smaller");
        try {
            String head = new String(file.getInputStream().readNBytes(16), java.nio.charset.StandardCharsets.UTF_8).replace("\uFEFF", "");
            if (!head.startsWith("WEBVTT")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Subtitles must be a WebVTT file starting with WEBVTT");
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the subtitles file");
        }
        String old = lesson.getCaptionsKey();
        lesson.setCaptionsKey(storageService.store("lesson-captions", file, com.elearning.storage.FileKind.CAPTIONS));
        TransactionUtils.afterCommit(() -> storageService.delete(old));
        return toLesson(lesson, true);
    }

    @Transactional
    public LessonResponse removeCaptions(Long lessonId, String email) {
        Lesson lesson = findManagedLesson(lessonId, email);
        String old = lesson.getCaptionsKey();
        lesson.setCaptionsKey(null);
        TransactionUtils.afterCommit(() -> storageService.delete(old));
        return toLesson(lesson, true);
    }

    @Transactional
    public LessonResponse removeVideo(Long lessonId, String email) {
        Lesson lesson = findManagedLesson(lessonId, email);
        String old = lesson.getVideoKey();
        lesson.setVideoKey(null);
        TransactionUtils.afterCommit(() -> storageService.delete(old));
        LessonResponse out = toLesson(lesson, true);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.LessonUpdated, out.id(), null, out);
        return out;
    }

    // ---------- helpers ----------

    private static String videoFolder(Long lessonId) {
        return "lesson-videos/" + lessonId;
    }

    private void setVideo(Lesson lesson, String key, Integer durationSeconds) {
        String old = lesson.getVideoKey();
        lesson.setVideoKey(key);
        lesson.setType(LessonType.VIDEO);
        if (durationSeconds != null) {
            lesson.setDurationSeconds(durationSeconds);
        }
        if (old != null && !old.equals(key)) {
            TransactionUtils.afterCommit(() -> storageService.delete(old));
        }
    }

    private void applyLesson(Lesson lesson, LessonRequest r) {
        lesson.setTitle(r.title().trim());
        lesson.setType(r.type());
        if (r.type() == LessonType.LTI) {
            String id = r.content() == null ? "" : r.content().trim();
            if (!id.matches("^\\d+$")) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Choose the LTI tool for this lesson");
            lesson.setContent(id);
        } else if (r.type() == LessonType.EMBED) {
            String url = r.content() == null ? "" : r.content().trim();
            if (!url.matches("^https://[^\\s<>\"]+$")) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                        "An embedded tool needs its https:// address (for example an H5P, YouTube or Google Slides link)");
            }
            lesson.setContent(url);
        } else {
            lesson.setContent(r.content());
        }
        lesson.setPreview(Boolean.TRUE.equals(r.preview()));
        if (r.durationSeconds() != null) {
            lesson.setDurationSeconds(r.durationSeconds());
        }
    }

    private CourseSection findManagedSection(Long sectionId, String email) {
        CourseSection section = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Section not found"));
        courseService.requireManageable(section.getCourse().getId(), email);
        return section;
    }

    private Lesson findManagedLesson(Long lessonId, String email) {
        Lesson lesson = lessonRepository.findById(lessonId)
                .orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        courseService.requireManageable(lesson.getSection().getCourse().getId(), email);
        return lesson;
    }

    /** ids must be exactly the current children (any order); assigns sort_order 1..n. */
    private static <T> void applyOrder(List<T> items, List<Long> ids, Function<T, Long> idOf,
                                       java.util.function.ObjIntConsumer<T> setOrder) {
        Map<Long, T> byId = items.stream().collect(Collectors.toMap(idOf, Function.identity()));
        if (ids.size() != byId.size() || !byId.keySet().equals(new HashSet<>(ids))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids must list every item exactly once");
        }
        for (int i = 0; i < ids.size(); i++) {
            setOrder.accept(byId.get(ids.get(i)), i + 1);
        }
    }

    private LessonResponse toLesson(Lesson l, boolean unlocked) {
        return toLesson(l, unlocked, false, null, List.of(), null);
    }

    private LessonResponse toLesson(Lesson l, boolean unlocked, boolean enrolled, LessonProgress p,
                                    List<com.elearning.resource.service.ResourceService.ResourceView> files, Long assessmentId) {
        return new LessonResponse(
                l.getId(), l.getSection().getId(), l.getTitle(), l.getType(), l.isPreview(),
                l.getDurationSeconds(), l.getSortOrder(), l.getVideoKey() != null, unlocked,
                unlocked ? storageService.privateUrl(l.getVideoKey()) : null,
                unlocked ? l.getContent() : null,
                enrolled ? (p != null && p.isCompleted()) : null,
                enrolled ? (p == null ? 0 : p.getPositionSeconds()) : null,
                unlocked ? files : List.of(), assessmentId,
                unlocked && l.getCaptionsKey() != null ? storageService.privateUrl(l.getCaptionsKey()) : null);
    }
}
