package com.elearning.dashboard.dto;

import com.elearning.earnings.dto.EarningsDtos.EarningsSummary;
import com.elearning.earnings.dto.EarningsDtos.MonthlyPoint;
import com.elearning.enrollment.dto.EnrollmentDtos.EnrollmentResponse;
import com.elearning.order.dto.OrderDtos.OrderResponse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class DashboardDtos {
    private DashboardDtos() {
    }

    public record LearnerDashboard(
            int enrolledCount, int inProgressCount, int completedCount,
            long lessonsCompleted, long learningSeconds,
            List<EnrollmentResponse> continueLearning,
            List<OrderResponse> recentOrders
    ) {
    }

    public record InstructorCourseStat(Long courseId, String title, long students, long sales, BigDecimal net) {
    }

    public record RecentEnrollment(String studentName, Long courseId, String courseTitle, LocalDateTime enrolledAt) {
    }

    public record InstructorDashboard(
            long publishedCourses, long draftCourses, long totalStudents, long newStudents30d,
            EarningsSummary earnings,
            List<InstructorCourseStat> topCourses,
            List<RecentEnrollment> recentEnrollments
    ) {
    }

    public record TopCourse(Long courseId, String title, String instructorName, long sales, BigDecimal gross) {
    }

    public record AdminDashboard(
            String currency,
            long totalUsers, long newUsers30d, Map<String, Long> usersByRole,
            long publishedCourses, long draftCourses, long totalEnrollments,
            long paidOrders, long pendingOrders, long refundedOrders,
            BigDecimal grossRevenue, BigDecimal platformRevenue, BigDecimal instructorEarnings,
            List<MonthlyPoint> monthlyRevenue,
            List<TopCourse> topCourses,
            List<OrderResponse> recentOrders
    ) {
    }
}
