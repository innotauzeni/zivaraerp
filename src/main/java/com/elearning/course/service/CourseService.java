package com.elearning.course.service;

import com.elearning.category.dto.CategoryResponse;
import com.elearning.category.service.CategoryService;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.common.util.SlugUtils;
import com.elearning.common.util.TransactionUtils;
import com.elearning.course.dto.CourseRequest;
import com.elearning.course.dto.CourseResponse;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseLevel;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.repository.CourseRepository;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CourseService {
    private final com.elearning.tenant.TenantLimits limits;
    private static final long MAX_THUMBNAIL_BYTES = 5L * 1024 * 1024;

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CourseRepository courseRepository;
    private final LessonRepository lessonRepository;
    private final com.elearning.enrollment.repository.EnrollmentRepository enrollmentRepository;
    private final CategoryService categoryService;
    private final com.elearning.review.repository.CourseReviewRepository reviewRepository;
    private final com.elearning.resource.repository.LessonResourceRepository resourceRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;

    @Transactional(readOnly = true)
    public Page<CourseResponse> searchPublished(Long categoryId, String q, com.elearning.course.entity.EducationLevel educationLevel, String classLevel, Pageable pageable) {
        String term = q == null ? "" : q.trim();
        com.elearning.course.entity.ClassLevel cl = com.elearning.course.entity.ClassLevel.parse(classLevel);
        return toPage(courseRepository.search(CourseStatus.PUBLISHED, categoryId, term, educationLevel, cl == null ? null : cl.name(), pageable));
    }

    /** Admin view: every course in any status. */
    @Transactional(readOnly = true)
    public Page<CourseResponse> adminSearch(CourseStatus status, String q, Pageable pageable) {
        return toPage(courseRepository.adminSearch(status, q == null ? "" : q.trim(), pageable));
    }

    @Transactional(readOnly = true)
    public Page<CourseResponse> listMine(String email, Pageable pageable) {
        User user = currentUser(email);
        return toPage(courseRepository.findByInstructor(user.getId(), pageable));
    }

    /** Published courses are public; unpublished ones are visible to managers and already-enrolled students. */
    @Transactional(readOnly = true)
    public CourseResponse get(Long id, String emailOrNull) {
        Course course = find(id);
        if (course.getStatus() != CourseStatus.PUBLISHED && !canManage(course, emailOrNull)
                && (emailOrNull == null || enrollmentRepository.findActiveByUserEmailAndCourseId(emailOrNull, id).isEmpty())) {
            throw new ResourceNotFoundException("Course not found");
        }
        return toResponse(course);
    }

    @Transactional
    public CourseResponse create(String email, CourseRequest request) {
        limits.checkCourses();
        User instructor = currentUser(email);
        Course course = new Course();
        apply(course, request);
        course.setInstructor(instructor);
        course.setSlug(SlugUtils.unique(request.title(), 180, courseRepository::existsBySlug));
        CourseResponse out = toResponse(courseRepository.save(course));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CourseCreated, out.id(), null, out);
        return out;
    }

    @Transactional
    public CourseResponse update(Long id, String email, CourseRequest request) {
        Course course = requireManageable(id, email);
        apply(course, request);
        CourseResponse out = toResponse(course);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CourseUpdated, out.id(), null, out);
        return out;
    }

    @Transactional
    public CourseResponse setPublished(Long id, String email, boolean published) {
        Course course = requireManageable(id, email);
        if (published) {
            if (course.getThumbnailKey() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a thumbnail before publishing");
            }
            if (lessonRepository.countBySectionCourseId(id) == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one lesson before publishing");
            }
        }
        course.setStatus(published ? CourseStatus.PUBLISHED : CourseStatus.DRAFT);
        CourseResponse out = toResponse(course);
        webhooks.publish(published ? com.elearning.integration.webhook.WebhookEvent.CoursePublished : com.elearning.integration.webhook.WebhookEvent.CourseUnpublished, out.id(), null, out);
        return out;
    }

    @Transactional
    public CourseResponse uploadThumbnail(Long id, String email, MultipartFile file) {
        Course course = requireManageable(id, email);
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        }
        if (file.getSize() > MAX_THUMBNAIL_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Thumbnail must be 5MB or smaller");
        }
        String oldKey = course.getThumbnailKey();
        course.setThumbnailKey(storageService.store("course-thumbnails", file, FileKind.IMAGE));
        TransactionUtils.afterCommit(() -> storageService.delete(oldKey));
        return toResponse(course);
    }

    @Transactional
    public void delete(Long id, String email) {
        Course course = requireManageable(id, email);
        if (enrollmentRepository.existsByCourseId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Course has enrolled students; unpublish it instead of deleting");
        }
        String thumbnail = course.getThumbnailKey();
        List<String> videos = new java.util.ArrayList<>(lessonRepository.findVideoKeysByCourseId(id));
        videos.addAll(resourceRepository.fileKeysByCourse(id));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CourseDeleted, course.getId(), null, com.elearning.integration.webhook.WebhookDocuments.deleted(course.getId(), course.getTitle()));
        courseRepository.delete(course); // sections & lessons are removed by ON DELETE CASCADE
        TransactionUtils.afterCommit(() -> {
            storageService.delete(thumbnail);
            videos.forEach(storageService::delete);
        });
    }

    // ---------- access helpers (also used by the curriculum module) ----------

    /** Loads the course and checks the caller owns it or has courses.manage_all. */
    public Course requireManageable(Long courseId, String email) {
        Course course = find(courseId);
        if (!canManage(course, email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot manage this course");
        }
        return course;
    }

    public boolean canManage(Course course, String emailOrNull) {
        if (emailOrNull == null) return false;
        if (CurrentUser.hasAuthority(PermissionNames.COURSES_MANAGE_ALL)) return true;
        return userRepository.findByEmail(emailOrNull)
                .map(u -> u.getId().equals(course.getInstructor().getId()))
                .orElse(false);
    }

    public Course find(Long id) {
        return courseRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Course not found"));
    }

    // ---------- private ----------

    private void apply(Course course, CourseRequest request) {
        course.setTitle(request.title().trim());
        course.setDescription(request.description().trim());
        course.setPrice(request.price());
        course.setLevel(request.level() == null ? CourseLevel.ALL_LEVELS : request.level());
        course.setCategory(categoryService.find(request.categoryId()));
        com.elearning.course.entity.ClassLevel cl = com.elearning.course.entity.ClassLevel.parse(request.classLevel());
        course.setClassLevel(cl == null ? null : cl.name());
        course.setEducationLevel(request.educationLevel() != null ? request.educationLevel() : cl == null ? null : cl.stage());
    }

    private User currentUser(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    /** Maps a page of courses with student counts loaded in one query. */
    public Page<CourseResponse> toPage(Page<Course> page) {
        java.util.Map<Long, Long> students = studentCounts(page.getContent());
        java.util.Map<Long, Object[]> ratings = ratingStats(page.getContent());
        return page.map(c -> toResponse(c, students.getOrDefault(c.getId(), 0L), ratings.get(c.getId())));
    }

    public List<CourseResponse> toResponses(List<Course> courses) {
        java.util.Map<Long, Long> students = studentCounts(courses);
        java.util.Map<Long, Object[]> ratings = ratingStats(courses);
        return courses.stream().map(c -> toResponse(c, students.getOrDefault(c.getId(), 0L), ratings.get(c.getId()))).toList();
    }

    /** courseId -> [courseId, avg, count] in one query. */
    private java.util.Map<Long, Object[]> ratingStats(List<Course> courses) {
        java.util.Map<Long, Object[]> m = new java.util.HashMap<>();
        if (courses.isEmpty()) return m;
        for (Object[] r : reviewRepository.statsByCourseIds(courses.stream().map(Course::getId).toList())) m.put((Long) r[0], r);
        return m;
    }

    private java.util.Map<Long, Long> studentCounts(List<Course> courses) {
        java.util.Map<Long, Long> m = new java.util.HashMap<>();
        if (courses.isEmpty()) return m;
        for (Object[] r : enrollmentRepository.countByCourseIds(courses.stream().map(Course::getId).toList())) {
            m.put((Long) r[0], ((Number) r[1]).longValue());
        }
        return m;
    }

    private CourseResponse toResponse(Course c) {
        return toResponses(List.of(c)).get(0);
    }

    private CourseResponse toResponse(Course c, long students, Object[] rating) {
        Double avg = rating == null ? null : Math.round(((Number) rating[1]).doubleValue() * 10.0) / 10.0;
        long ratingCount = rating == null ? 0 : ((Number) rating[2]).longValue();
        return new CourseResponse(
                c.getId(), c.getTitle(), c.getSlug(), c.getDescription(), c.getPrice(),
                c.getLevel(), c.getStatus(), storageService.publicUrl(c.getThumbnailKey()),
                CategoryResponse.from(c.getCategory()),
                new CourseResponse.InstructorSummary(c.getInstructor().getId(), c.getInstructor().getFullName()),
                students, avg, ratingCount, c.getCreatedAt(), c.getUpdatedAt(), c.getEducationLevel(), c.getClassLevel(),
                c.getFeaturedUntil() != null && c.getFeaturedUntil().isAfter(java.time.LocalDateTime.now()));
    }
}
