package com.elearning.dashboard.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.repository.CourseRepository;
import com.elearning.dashboard.dto.DashboardDtos.*;
import com.elearning.earnings.dto.EarningsDtos.CourseEarnings;
import com.elearning.earnings.dto.EarningsDtos.EarningsSummary;
import com.elearning.earnings.repository.InstructorEarningRepository;
import com.elearning.earnings.service.EarningsService;
import com.elearning.enrollment.dto.EnrollmentDtos.EnrollmentResponse;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import com.elearning.payment.PaymentProperties;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final OrderRepository orderRepository;
    private final InstructorEarningRepository earningRepository;
    private final EnrollmentService enrollmentService;
    private final EarningsService earningsService;
    private final PaymentProperties paymentProperties;

    @Transactional(readOnly = true)
    public LearnerDashboard learner(String email) {
        List<EnrollmentResponse> enrollments = enrollmentService.myLearning(email); // already most-recent first
        int completed = (int) enrollments.stream().filter(e -> e.completedAt() != null).count();
        List<EnrollmentResponse> continueLearning = enrollments.stream()
                .filter(e -> e.completedAt() == null).limit(4).toList();
        List<OrderResponse> orders = orderRepository.findMine(email).stream().limit(3).map(OrderResponse::from).toList();
        return new LearnerDashboard(enrollments.size(), enrollments.size() - completed, completed,
                progressRepository.countCompletedByEmail(email), progressRepository.sumCompletedSeconds(email),
                continueLearning, orders);
    }

    @Transactional(readOnly = true)
    public InstructorDashboard instructor(String email) {
        User me = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Long id = me.getId();
        EarningsSummary earnings = earningsService.summary(id);

        Map<Long, Long> students = toLongMap(enrollmentRepository.countPerCourseForInstructor(id));
        Map<Long, CourseEarnings> money = earnings.byCourse().stream()
                .filter(c -> c.courseId() != null)
                .collect(Collectors.toMap(CourseEarnings::courseId, Function.identity()));
        List<InstructorCourseStat> top = courseRepository.findByInstructor(id, PageRequest.of(0, 100)).stream()
                .map(c -> {
                    CourseEarnings m = money.get(c.getId());
                    return new InstructorCourseStat(c.getId(), c.getTitle(), students.getOrDefault(c.getId(), 0L),
                            m == null ? 0 : m.sales(), m == null ? BigDecimal.ZERO : m.net());
                })
                .sorted(Comparator.comparing(InstructorCourseStat::net).reversed()
                        .thenComparing(Comparator.comparingLong(InstructorCourseStat::students).reversed()))
                .limit(5)
                .toList();

        List<RecentEnrollment> recent = enrollmentRepository.recentForInstructor(id, PageRequest.of(0, 6)).stream()
                .map(e -> new RecentEnrollment(e.getUser().getFullName(), e.getCourse().getId(),
                        e.getCourse().getTitle(), e.getCreatedAt()))
                .toList();

        return new InstructorDashboard(
                courseRepository.countByInstructorIdAndStatus(id, CourseStatus.PUBLISHED),
                courseRepository.countByInstructorIdAndStatus(id, CourseStatus.DRAFT),
                enrollmentRepository.countByCourseInstructorId(id),
                enrollmentRepository.countByCourseInstructorIdAndCreatedAtAfter(id, LocalDateTime.now().minusDays(30)),
                earnings, top, recent);
    }

    @Transactional(readOnly = true)
    public AdminDashboard admin() {
        Map<String, Long> byRole = new TreeMap<>(toStringLongMap(userRepository.countByRole()));
        Object[] totals = earningRepository.platformTotals().get(0);
        List<TopCourse> top = earningRepository.topCourses(PageRequest.of(0, 5)).stream()
                .map(r -> new TopCourse((Long) r[0], (String) r[1], (String) r[2], ((Number) r[3]).longValue(),
                        (BigDecimal) r[4]))
                .toList();
        List<OrderResponse> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 6))
                .map(OrderResponse::from).getContent();

        return new AdminDashboard(paymentProperties.currency(),
                userRepository.count(), userRepository.countByCreatedAtAfter(LocalDateTime.now().minusDays(30)), byRole,
                courseRepository.countByStatus(CourseStatus.PUBLISHED), courseRepository.countByStatus(CourseStatus.DRAFT),
                enrollmentRepository.count(),
                orderRepository.countByStatus(OrderStatus.PAID), orderRepository.countByStatus(OrderStatus.PENDING),
                orderRepository.countByStatus(OrderStatus.REFUNDED),
                (BigDecimal) totals[0], (BigDecimal) totals[1], (BigDecimal) totals[2],
                earningsService.monthly(null, 12), top, recent);
    }

    private static Map<Long, Long> toLongMap(List<Object[]> rows) {
        Map<Long, Long> m = new HashMap<>();
        rows.forEach(r -> m.put((Long) r[0], ((Number) r[1]).longValue()));
        return m;
    }

    private static Map<String, Long> toStringLongMap(List<Object[]> rows) {
        Map<String, Long> m = new HashMap<>();
        rows.forEach(r -> m.put((String) r[0], ((Number) r[1]).longValue()));
        return m;
    }
}
