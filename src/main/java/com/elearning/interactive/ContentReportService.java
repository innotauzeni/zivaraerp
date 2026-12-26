package com.elearning.interactive;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.LessonRepository;

/** Who opened an interactive lesson (built activity or uploaded SCORM / xAPI / cmi5 package), who finished and their scores. */
@Service
public class ContentReportService {
    private final JdbcTemplate jdbc;
    private final LessonRepository lessons;
    private final CourseService courses;

    public ContentReportService(JdbcTemplate jdbc, LessonRepository lessons, CourseService courses) {
        this.jdbc = jdbc;
        this.lessons = lessons;
        this.courses = courses;
    }

    public record Row(Long userId, String name, String email, String status, BigDecimal score, BigDecimal bestScore, int attempts, boolean completed,
                      LocalDateTime lastActivity, Integer timeSeconds) {
    }

    public record Report(Long lessonId, String title, String type, int enrolled, int started, int completed, BigDecimal averageScore, List<Row> learners) {
    }

    @Transactional(readOnly = true)
    public Report report(Long lessonId, String email) {
        Lesson l = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        Long courseId = l.getSection().getCourse().getId();
        courses.requireManageable(courseId, email);
        String enrolledSql = "SELECT u.id, u.full_name, u.email, e.id eid FROM enrollments e JOIN users u ON u.id = e.user_id WHERE e.course_id = ?";
        List<Row> rows;
        if (l.getType() == LessonType.INTERACTIVE) {
            rows = jdbc.query("SELECT x.id, x.full_name, x.email, a.n, a.best, a.passed, a.last_at, a.total_time, "
                            + "(SELECT score_percent FROM interactive_attempts z WHERE z.lesson_id = ? AND z.user_id = x.id ORDER BY z.id DESC LIMIT 1) last_score "
                            + "FROM (" + enrolledSql + ") x LEFT JOIN (SELECT user_id, COUNT(*) n, MAX(score_percent) best, MAX(passed + 0) passed, MAX(created_at) last_at, "
                            + "SUM(COALESCE(duration_seconds, 0)) total_time FROM interactive_attempts WHERE lesson_id = ? GROUP BY user_id) a ON a.user_id = x.id "
                            + "ORDER BY a.last_at IS NULL, a.last_at DESC, x.full_name",
                    (rs, i) -> {
                        int n = rs.getInt("n");
                        boolean passed = rs.getInt("passed") == 1;
                        return new Row(rs.getLong("id"), rs.getString("full_name"), rs.getString("email"), n == 0 ? "Not started" : passed ? "Passed" : "Tried, not passed",
                                rs.getBigDecimal("last_score"), rs.getBigDecimal("best"), n, passed,
                                rs.getTimestamp("last_at") == null ? null : rs.getTimestamp("last_at").toLocalDateTime(), n == 0 ? null : rs.getInt("total_time"));
                    }, lessonId, courseId, lessonId);
        } else if (l.getType() == LessonType.SCORM) {
            rows = jdbc.query("SELECT x.id, x.full_name, x.email, r.status, r.score_raw, r.completed, r.updated_at, "
                            + "(SELECT COUNT(*) FROM xapi_statements s WHERE s.lesson_id = ? AND s.user_id = x.id) stmts "
                            + "FROM (" + enrolledSql + ") x LEFT JOIN scorm_registrations r ON r.user_id = x.id AND r.lesson_id = ? "
                            + "ORDER BY r.updated_at IS NULL, r.updated_at DESC, x.full_name",
                    (rs, i) -> {
                        boolean started = rs.getTimestamp("updated_at") != null || rs.getInt("stmts") > 0;
                        boolean done = rs.getBoolean("completed");
                        String st = rs.getString("status");
                        return new Row(rs.getLong("id"), rs.getString("full_name"), rs.getString("email"),
                                !started ? "Not started" : done ? (st == null ? "Completed" : cap(st)) : st == null ? "In progress" : cap(st),
                                rs.getBigDecimal("score_raw"), rs.getBigDecimal("score_raw"), started ? 1 : 0, done,
                                rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toLocalDateTime(), null);
                    }, lessonId, courseId, lessonId);
        } else {
            rows = jdbc.query("SELECT x.id, x.full_name, x.email, p.completed, p.updated_at FROM (" + enrolledSql + ") x "
                            + "LEFT JOIN lesson_progress p ON p.enrollment_id = x.eid AND p.lesson_id = ? ORDER BY p.updated_at IS NULL, p.updated_at DESC, x.full_name",
                    (rs, i) -> {
                        boolean done = rs.getBoolean("completed");
                        boolean started = rs.getTimestamp("updated_at") != null;
                        return new Row(rs.getLong("id"), rs.getString("full_name"), rs.getString("email"), done ? "Completed" : started ? "In progress" : "Not started",
                                null, null, started ? 1 : 0, done, started ? rs.getTimestamp("updated_at").toLocalDateTime() : null, null);
                    }, courseId, lessonId);
        }
        int started = (int) rows.stream().filter(r -> r.attempts() > 0).count();
        int completed = (int) rows.stream().filter(Row::completed).count();
        List<BigDecimal> scores = rows.stream().map(Row::bestScore).filter(s -> s != null).toList();
        BigDecimal avg = scores.isEmpty() ? null : scores.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(scores.size()), 1, RoundingMode.HALF_UP);
        return new Report(lessonId, l.getTitle(), l.getType().name(), rows.size(), started, completed, avg, rows);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' ');
    }
}
