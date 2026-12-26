package com.elearning.course.service;

import com.elearning.category.dto.CategoryResponse;
import com.elearning.category.repository.CategoryRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.dto.CourseResponse;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.repository.CourseRepository;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.user.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Public landing page data and instructor profiles. */
@Service
@RequiredArgsConstructor
public class CatalogHomeService {
    private static final int ROW = 8;

    private final CourseRepository courseRepository;
    private final CategoryRepository categoryRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;
    private final AccountService accountService;

    public record Stats(long courses, long learners, long instructors, long categories) {
    }

    public record CategoryRow(CategoryResponse category, List<CourseResponse> courses) {
    }

    public record HomeResponse(Stats stats, List<CourseResponse> popular, List<CourseResponse> newest,
                               List<CategoryRow> categories) {
    }

    public record InstructorProfile(Long id, String fullName, String headline, String bio, String avatarUrl,
                                    long students, int courseCount, List<CourseResponse> courses) {
    }

    @Transactional(readOnly = true)
    public HomeResponse home() {
        PageRequest newestPage = PageRequest.of(0, ROW, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<CourseResponse> newest = courseService.toPage(courseRepository.search(CourseStatus.PUBLISHED, null, "", null, null, newestPage)).getContent();

        // popular = most enrollments; top up with newest when there is little activity yet
        List<Long> ids = enrollmentRepository.popularCourseIds(PageRequest.of(0, ROW));
        Map<Long, Course> byId = courseRepository.findByIdInAndStatus(ids, CourseStatus.PUBLISHED).stream()
                .collect(Collectors.toMap(Course::getId, Function.identity()));
        List<CourseResponse> popular = courseService.toResponses(ids.stream().map(byId::get).filter(c -> c != null).toList());
        if (popular.size() < ROW) {
            List<Long> have = popular.stream().map(CourseResponse::id).toList();
            popular = java.util.stream.Stream.concat(popular.stream(), newest.stream().filter(c -> !have.contains(c.id())))
                    .limit(ROW).toList();
        }

        List<CategoryRow> rows = categoryRepository.findAllByOrderByNameAsc().stream()
                .map(cat -> new CategoryRow(CategoryResponse.from(cat), courseService.toPage(
                        courseRepository.search(CourseStatus.PUBLISHED, cat.getId(), "", null, null, newestPage)).getContent()))
                .filter(r -> !r.courses().isEmpty())
                .sorted(Comparator.comparingInt((CategoryRow r) -> r.courses().size()).reversed())
                .limit(6)
                .toList();

        Stats stats = new Stats(courseRepository.countByStatus(CourseStatus.PUBLISHED),
                enrollmentRepository.countDistinctLearners(), courseRepository.countPublishingInstructors(),
                categoryRepository.count());
        return new HomeResponse(stats, popular, newest, rows);
    }

    /** Public instructor page; only people with published courses have one. */
    @Transactional(readOnly = true)
    public InstructorProfile instructor(Long userId) {
        User u = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Instructor not found"));
        List<CourseResponse> courses = courseService.toResponses(
                courseRepository.findByInstructorIdAndStatusOrderByCreatedAtDesc(userId, CourseStatus.PUBLISHED));
        if (courses.isEmpty()) throw new ResourceNotFoundException("Instructor not found");
        return new InstructorProfile(u.getId(), u.getFullName(), u.getHeadline(), u.getBio(), accountService.avatarUrl(u),
                courses.stream().mapToLong(CourseResponse::students).sum(), courses.size(), courses);
    }
}
