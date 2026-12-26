package com.elearning.assignment;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;

import lombok.RequiredArgsConstructor;

/**
 * Marks in one place: quiz and exam results (best attempt) and assignment marks, per learner and course.
 * The overall mark is the average of every item with a result; work past its due date with no submission counts as 0.
 */
@Service
@RequiredArgsConstructor
public class GradebookService {
    private final JdbcTemplate jdbc;
    private final CourseService courseService;

    /** One gradebook column: a quiz, exam or assignment. */
    public record Column(String key, String kind, Long id, String title, Integer maxPoints, LocalDateTime dueAt) {
    }

    /** One result. status: PASSED/FAILED (quiz, exam), GRADED, SUBMITTED, LATE, MISSING, NONE. */
    public record Cell(Integer percent, Integer points, String status) {
    }

    public record Row(Long userId, String name, String email, int progress, boolean completed, Integer average, int missing,
                      Map<String, Cell> cells) {
    }

    public record CourseGradebook(Long courseId, String courseTitle, List<Column> columns, List<Row> rows, Integer classAverage) {
    }

    public record Item(String kind, Long id, String title, Integer percent, Integer points, Integer maxPoints, String status,
                       String feedback, LocalDateTime dueAt) {
    }

    public record CourseReport(Long courseId, String courseTitle, String instructorName, int progress, boolean completed,
                               LocalDateTime completedAt, String certificateCode, Integer average, int missing, List<Item> items) {
    }

    // ------------------------------------------------------------------ teacher view
    @Transactional(readOnly = true)
    public CourseGradebook course(Long courseId, String email) {
        Course course = courseService.requireManageable(courseId, email);
        List<Column> columns = columns(courseId);
        LocalDateTime now = LocalDateTime.now();

        record Learner(long enrollmentId, long userId, String name, String email, boolean completed) {
        }
        List<Learner> learners = jdbc.query("SELECT e.id, u.id uid, u.full_name, u.email, e.completed_at FROM enrollments e JOIN users u ON u.id = e.user_id "
                + "WHERE e.course_id = ? ORDER BY u.full_name", (rs, i) -> new Learner(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                rs.getTimestamp(5) != null), courseId);
        long totalLessons = lessonCount(courseId);
        Map<Long, Long> done = new HashMap<>();
        jdbc.query("SELECT lp.enrollment_id, COUNT(*) FROM lesson_progress lp JOIN enrollments e ON e.id = lp.enrollment_id "
                + "WHERE e.course_id = ? AND lp.completed = 1 GROUP BY lp.enrollment_id", rs -> { done.put(rs.getLong(1), rs.getLong(2)); }, courseId);
        Map<String, Integer> best = bestAttempts("s.course_id = ?", courseId);
        Map<String, Object[]> subs = submissions("a.course_id = ?", courseId);
        Map<Long, Integer> passMarks = passMarks(courseId);

        List<Row> rows = new ArrayList<>();
        int sum = 0, counted = 0;
        for (Learner l : learners) {
            Map<String, Cell> cells = new HashMap<>();
            List<Integer> percents = new ArrayList<>();
            int missing = 0;
            for (Column c : columns) {
                Cell cell = cell(c, l.userId(), best, subs, passMarks, now);
                cells.put(c.key(), cell);
                if (cell.percent() != null) percents.add(cell.percent());
                if ("MISSING".equals(cell.status())) missing++;
            }
            Integer avg = percents.isEmpty() ? null : (int) Math.round(percents.stream().mapToInt(Integer::intValue).average().orElse(0));
            if (avg != null) { sum += avg; counted++; }
            int progress = totalLessons == 0 ? 0 : (int) Math.min(100, done.getOrDefault(l.enrollmentId(), 0L) * 100 / totalLessons);
            rows.add(new Row(l.userId(), l.name(), l.email(), progress, l.completed(), avg, missing, cells));
        }
        return new CourseGradebook(courseId, course.getTitle(), columns, rows, counted == 0 ? null : Math.round((float) sum / counted));
    }

    /** The gradebook as CSV (opens in Excel). */
    public String csv(Long courseId, String email) {
        CourseGradebook g = course(courseId, email);
        StringBuilder sb = new StringBuilder("\uFEFF");
        List<String> head = new ArrayList<>(List.of("Learner", "Email", "Progress %", "Overall %", "Missing"));
        g.columns().forEach(c -> head.add(c.title() + (c.kind().equals("ASSIGNMENT") ? " (/" + c.maxPoints() + ")" : " (%)")));
        sb.append(String.join(",", head.stream().map(GradebookService::csvCell).toList())).append("\r\n");
        for (Row r : g.rows()) {
            List<String> line = new ArrayList<>(List.of(r.name(), r.email(), String.valueOf(r.progress()),
                    r.average() == null ? "" : String.valueOf(r.average()), String.valueOf(r.missing())));
            for (Column c : g.columns()) {
                Cell cell = r.cells().get(c.key());
                String v = cell == null ? "" : c.kind().equals("ASSIGNMENT")
                        ? (cell.points() != null ? String.valueOf(cell.points()) : label(cell.status()))
                        : (cell.percent() != null ? String.valueOf(cell.percent()) : "");
                line.add(v);
            }
            sb.append(String.join(",", line.stream().map(GradebookService::csvCell).toList())).append("\r\n");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ learner / parent view
    /** Report card data for one learner across all their courses. */
    @Transactional(readOnly = true)
    public List<CourseReport> student(Long userId) {
        record Enr(long enrollmentId, long courseId, String title, String instructor, LocalDateTime completedAt) {
        }
        List<Enr> list = jdbc.query("SELECT e.id, c.id, c.title, i.full_name, e.completed_at FROM enrollments e JOIN courses c ON c.id = e.course_id "
                        + "JOIN users i ON i.id = c.instructor_id WHERE e.user_id = ? ORDER BY c.title",
                (rs, i) -> new Enr(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toLocalDateTime()), userId);
        if (list.isEmpty()) return List.of();
        Map<String, Integer> best = bestAttempts("a.user_id = ?", userId);
        Map<String, Object[]> subs = submissions("sub.user_id = ?", userId);
        Map<Long, String> certs = new HashMap<>();
        jdbc.query("SELECT course_id, code FROM certificates WHERE user_id = ?", rs -> { certs.put(rs.getLong(1), rs.getString(2)); }, userId);
        Map<Long, Long> done = new HashMap<>();
        jdbc.query("SELECT lp.enrollment_id, COUNT(*) FROM lesson_progress lp JOIN enrollments e ON e.id = lp.enrollment_id "
                + "WHERE e.user_id = ? AND lp.completed = 1 GROUP BY lp.enrollment_id", rs -> { done.put(rs.getLong(1), rs.getLong(2)); }, userId);
        LocalDateTime now = LocalDateTime.now();

        List<CourseReport> out = new ArrayList<>();
        for (Enr e : list) {
            List<Column> columns = columns(e.courseId());
            Map<Long, Integer> passMarks = passMarks(e.courseId());
            Map<Long, String> feedback = new HashMap<>();
            jdbc.query("SELECT sub.assignment_id, sub.feedback FROM assignment_submissions sub JOIN assignments a ON a.id = sub.assignment_id "
                    + "WHERE a.course_id = ? AND sub.user_id = ? AND sub.status = 'GRADED'", rs -> { feedback.put(rs.getLong(1), rs.getString(2)); }, e.courseId(), userId);
            List<Item> items = new ArrayList<>();
            List<Integer> percents = new ArrayList<>();
            int missing = 0;
            for (Column c : columns) {
                Cell cell = cell(c, userId, best, subs, passMarks, now);
                if (cell.percent() != null) percents.add(cell.percent());
                if ("MISSING".equals(cell.status())) missing++;
                items.add(new Item(c.kind(), c.id(), c.title(), cell.percent(), cell.points(), c.maxPoints(), cell.status(),
                        c.kind().equals("ASSIGNMENT") ? feedback.get(c.id()) : null, c.dueAt()));
            }
            long total = lessonCount(e.courseId());
            int progress = total == 0 ? 0 : (int) Math.min(100, done.getOrDefault(e.enrollmentId(), 0L) * 100 / total);
            Integer avg = percents.isEmpty() ? null : (int) Math.round(percents.stream().mapToInt(Integer::intValue).average().orElse(0));
            out.add(new CourseReport(e.courseId(), e.title(), e.instructor(), progress, e.completedAt() != null, e.completedAt(),
                    certs.get(e.courseId()), avg, missing, items));
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers
    private List<Column> columns(Long courseId) {
        List<Column> cols = new ArrayList<>(jdbc.query("SELECT id, type, title FROM assessments WHERE course_id = ? AND published = 1 ORDER BY type DESC, created_at",
                (rs, i) -> new Column("A" + rs.getLong(1), rs.getString(2), rs.getLong(1), rs.getString(3), null, null), courseId));
        cols.addAll(jdbc.query("SELECT id, title, max_points, due_at FROM assignments WHERE course_id = ? AND published = 1 ORDER BY COALESCE(due_at, created_at), id",
                (rs, i) -> new Column("H" + rs.getLong(1), "ASSIGNMENT", rs.getLong(1), rs.getString(2), rs.getInt(3),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toLocalDateTime()), courseId));
        return cols;
    }

    private long lessonCount(Long courseId) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM lessons l JOIN course_sections s ON s.id = l.section_id WHERE s.course_id = ?", Long.class, courseId);
        return n == null ? 0 : n;
    }

    private Map<Long, Integer> passMarks(Long courseId) {
        Map<Long, Integer> m = new HashMap<>();
        jdbc.query("SELECT id, pass_mark_percent FROM assessments WHERE course_id = ?", rs -> { m.put(rs.getLong(1), rs.getInt(2)); }, courseId);
        return m;
    }

    /** "assessmentId:userId" → best percent. */
    private Map<String, Integer> bestAttempts(String where, Object arg) {
        Map<String, Integer> m = new HashMap<>();
        jdbc.query("SELECT a.assessment_id, a.user_id, MAX(a.percent) FROM assessment_attempts a JOIN assessments s ON s.id = a.assessment_id "
                + "WHERE " + where + " AND a.status <> 'IN_PROGRESS' GROUP BY a.assessment_id, a.user_id",
                rs -> { m.put(rs.getLong(1) + ":" + rs.getLong(2), rs.getInt(3)); }, arg);
        return m;
    }

    /** "assignmentId:userId" → {points, status, late}. */
    private Map<String, Object[]> submissions(String where, Object arg) {
        Map<String, Object[]> m = new HashMap<>();
        jdbc.query("SELECT sub.assignment_id, sub.user_id, sub.points, sub.status, sub.late FROM assignment_submissions sub "
                + "JOIN assignments a ON a.id = sub.assignment_id WHERE " + where,
                rs -> { m.put(rs.getLong(1) + ":" + rs.getLong(2), new Object[]{(Integer) rs.getObject(3), rs.getString(4), rs.getBoolean(5)}); }, arg);
        return m;
    }

    private static Cell cell(Column c, long userId, Map<String, Integer> best, Map<String, Object[]> subs, Map<Long, Integer> passMarks, LocalDateTime now) {
        String key = c.id() + ":" + userId;
        if (!c.kind().equals("ASSIGNMENT")) {
            Integer p = best.get(key);
            if (p == null) return new Cell(null, null, "NONE");
            return new Cell(p, null, p >= passMarks.getOrDefault(c.id(), 50) ? "PASSED" : "FAILED");
        }
        Object[] s = subs.get(key);
        if (s == null) {
            boolean overdue = c.dueAt() != null && now.isAfter(c.dueAt());
            return overdue ? new Cell(0, null, "MISSING") : new Cell(null, null, "NONE");
        }
        Integer points = (Integer) s[0];
        if ("GRADED".equals(s[1]) && points != null) {
            int max = c.maxPoints() == null || c.maxPoints() == 0 ? 100 : c.maxPoints();
            return new Cell((int) Math.round(points * 100.0 / max), points, "GRADED");
        }
        return new Cell(null, null, Boolean.TRUE.equals(s[2]) ? "LATE" : "SUBMITTED");
    }

    private static String label(String status) {
        return switch (status) {
            case "MISSING" -> "missing";
            case "SUBMITTED" -> "to mark";
            case "LATE" -> "to mark (late)";
            default -> "";
        };
    }

    private static String csvCell(String v) {
        if (v == null) return "";
        String s = v.startsWith("=") || v.startsWith("+") || v.startsWith("-") || v.startsWith("@") ? "'" + v : v;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
