package com.elearning.live;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.coins.CoinLedger;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.tenant.TenantContext;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Live classes: scheduling, who may join, short-lived join tickets for the live room, attendance and paid tickets. */
@Service
public class LiveService {
    private static final long TICKET_SECONDS = 120;
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final CourseService courses;
    private final EnrollmentRepository enrollments;
    private final NotificationService notifications;
    private final CoinLedger ledger;
    private final byte[] key;

    public LiveService(JdbcTemplate jdbc, UserRepository users, CourseService courses, EnrollmentRepository enrollments,
                       NotificationService notifications, CoinLedger ledger, @Value("${app.jwt.secret}") String secret) {
        this.jdbc = jdbc;
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
        this.notifications = notifications;
        this.ledger = ledger;
        this.key = ("live:" + secret).getBytes(StandardCharsets.UTF_8);
    }

    public record SessionRequest(Long courseId, @NotBlank @Size(max = 200) String title, @Size(max = 1000) String description,
                                 LocalDateTime scheduledAt, @Min(5) @Max(600) Integer durationMinutes, @Min(0) @Max(100000) Integer priceCoins) {
    }

    public record SessionView(Long id, Long hostId, String hostName, Long courseId, String courseTitle, String title, String description,
                              LocalDateTime scheduledAt, Integer durationMinutes, String status, LocalDateTime startedAt, LocalDateTime endedAt,
                              int priceCoins, boolean isHost, boolean hasTicket, int online, int attended) {
    }

    public record Ticket(String ticket, String role, Long sessionId, String title) {
    }

    public record Attendee(Long userId, String name, String email, LocalDateTime firstJoined, LocalDateTime lastLeft, int minutes, int joins) {
    }

    /** Decoded join ticket. */
    public record Pass(long sessionId, long userId, String role, String tenant, String name) {
    }

    private LiveHub hub;

    void attach(LiveHub hub) {
        this.hub = hub;
    }

    // ------------------------------------------------------------------ sessions
    @Transactional
    public SessionView create(String email, SessionRequest r) {
        User me = user(email);
        Course c = r.courseId() == null ? null : courses.requireManageable(r.courseId(), email);
        jdbc.update("INSERT INTO live_sessions (host_id, course_id, title, description, scheduled_at, duration_minutes, price_coins, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW(6), NOW(6))", me.getId(), c == null ? null : c.getId(), r.title().trim(),
                r.description() == null || r.description().isBlank() ? null : r.description().trim(), r.scheduledAt(), r.durationMinutes(),
                r.priceCoins() == null ? 0 : r.priceCoins());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (c != null) {
            String when = r.scheduledAt() == null ? "now" : r.scheduledAt().toLocalDate() + " at " + r.scheduledAt().toLocalTime().toString().substring(0, 5);
            notifications.notifyAll(enrollments.activeUserIds(c.getId(), LocalDateTime.now()), me.getId(), NotificationType.ANNOUNCEMENT,
                    "Live class: " + r.title().trim(), c.getTitle() + " — " + when + ". Join from Live classes.", "/live?session=" + id);
        }
        return get(id, email);
    }

    @Transactional
    public SessionView update(Long id, String email, SessionRequest r) {
        Map<String, Object> s = row(id);
        requireHost(s, email);
        Course c = r.courseId() == null ? null : courses.requireManageable(r.courseId(), email);
        jdbc.update("UPDATE live_sessions SET course_id = ?, title = ?, description = ?, scheduled_at = ?, duration_minutes = ?, price_coins = ?, updated_at = NOW(6) WHERE id = ?",
                c == null ? null : c.getId(), r.title().trim(), r.description(), r.scheduledAt(), r.durationMinutes(), r.priceCoins() == null ? 0 : r.priceCoins(), id);
        return get(id, email);
    }

    @Transactional
    public void delete(Long id, String email) {
        requireHost(row(id), email);
        jdbc.update("DELETE FROM live_sessions WHERE id = ?", id);
    }

    @Transactional(readOnly = true)
    public List<SessionView> list(String email) {
        User me = user(email);
        List<Long> courseIds = enrollments.findMyLearning(email).stream().map(e -> e.getCourse().getId()).distinct().toList();
        String in = courseIds.isEmpty() ? "NULL" : String.join(",", courseIds.stream().map(String::valueOf).toList());
        List<Long> ids = jdbc.queryForList("SELECT id FROM live_sessions WHERE (host_id = ? OR course_id IN (" + in + ") OR (course_id IS NULL AND status <> 'ENDED')) "
                + "AND (status <> 'ENDED' OR ended_at >= NOW() - INTERVAL 14 DAY) ORDER BY FIELD(status, 'LIVE', 'SCHEDULED', 'ENDED'), COALESCE(scheduled_at, created_at)", Long.class, me.getId());
        return ids.stream().map(id -> view(row(id), me)).toList();
    }

    @Transactional(readOnly = true)
    public SessionView get(Long id, String email) {
        return view(row(id), user(email));
    }

    @Transactional
    public SessionView start(Long id, String email) {
        requireHost(row(id), email);
        jdbc.update("UPDATE live_sessions SET status = 'LIVE', started_at = COALESCE(started_at, NOW(6)), ended_at = NULL, updated_at = NOW(6) WHERE id = ?", id);
        return get(id, email);
    }

    @Transactional
    public SessionView end(Long id, String email) {
        requireHost(row(id), email);
        markEnded(id);
        if (hub != null) hub.endRoom(TenantContext.code(), id);
        return get(id, email);
    }

    void markEnded(long id) {
        jdbc.update("UPDATE live_sessions SET status = 'ENDED', ended_at = NOW(6), updated_at = NOW(6) WHERE id = ? AND status <> 'ENDED'", id);
    }

    @Transactional
    public SessionView buyTicket(Long id, String email) {
        User me = user(email);
        Map<String, Object> s = row(id);
        int price = ((Number) s.get("price_coins")).intValue();
        if (price <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This class is free");
        Integer has = jdbc.queryForObject("SELECT COUNT(*) FROM live_tickets WHERE session_id = ? AND user_id = ?", Integer.class, id, me.getId());
        if (has != null && has > 0) return get(id, email);
        String ref = "LIVE-" + id + "-" + me.getId();
        if (!ledger.settings().enabled()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Paid live classes need coins, which are switched off here");
        ledger.debit(me.getId(), price, "TICKET", ref, "Live class: " + s.get("title"));
        ledger.paySeller(((Number) s.get("host_id")).longValue(), price, "EARN_TICKET", ref, "Ticket sold: " + s.get("title"));
        jdbc.update("INSERT INTO live_tickets (session_id, user_id, coins) VALUES (?, ?, ?)", id, me.getId(), price);
        return get(id, email);
    }

    /** A 2-minute pass to open the live room's WebSocket (browsers cannot send the sign-in token there). */
    @Transactional(readOnly = true)
    public Ticket ticket(Long id, String email) {
        User me = user(email);
        Map<String, Object> s = row(id);
        boolean host = ((Number) s.get("host_id")).longValue() == me.getId() || isAdmin();
        String status = (String) s.get("status");
        if ("ENDED".equals(status)) throw new ResponseStatusException(HttpStatus.CONFLICT, "This class has ended");
        if (!host) requireAccess(s, me, email);
        String role = host && ((Number) s.get("host_id")).longValue() == me.getId() ? "HOST" : host ? "COHOST" : "STUDENT";
        long exp = Instant.now().getEpochSecond() + TICKET_SECONDS;
        String payload = id + "|" + me.getId() + "|" + role + "|" + exp + "|" + TenantContext.code() + "|" + me.getFullName().replace("|", " ");
        String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return new Ticket(b64 + "." + sign(payload), role, id, (String) s.get("title"));
    }

    Pass verify(String ticket) {
        try {
            int dot = ticket.lastIndexOf('.');
            String payload = new String(Base64.getUrlDecoder().decode(ticket.substring(0, dot)), StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8), ticket.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) return null;
            String[] p = payload.split("\\|", 6);
            if (Long.parseLong(p[3]) < Instant.now().getEpochSecond()) return null;
            return new Pass(Long.parseLong(p[0]), Long.parseLong(p[1]), p[2], p[4], p[5]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Transactional(readOnly = true)
    public List<Attendee> attendance(Long id, String email) {
        requireHost(row(id), email);
        return jdbc.query("SELECT u.id, u.full_name, u.email, MIN(a.joined_at), MAX(a.left_at), COALESCE(SUM(a.seconds), 0), COUNT(*) FROM live_attendance a "
                        + "JOIN users u ON u.id = a.user_id WHERE a.session_id = ? GROUP BY u.id, u.full_name, u.email ORDER BY u.full_name",
                (rs, i) -> new Attendee(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toLocalDateTime(),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toLocalDateTime(), (int) Math.round(rs.getLong(6) / 60.0), rs.getInt(7)), id);
    }

    // attendance rows, written by the live room
    long joined(long sessionId, long userId) {
        jdbc.update("INSERT INTO live_attendance (session_id, user_id, joined_at) VALUES (?, ?, NOW(6))", sessionId, userId);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    void left(long attendanceId) {
        jdbc.update("UPDATE live_attendance SET left_at = NOW(6), seconds = TIMESTAMPDIFF(SECOND, joined_at, NOW(6)) WHERE id = ?", attendanceId);
    }

    void saveMessage(long sessionId, Long userId, String name, String kind, String body) {
        jdbc.update("INSERT INTO live_messages (session_id, user_id, user_name, kind, body) VALUES (?, ?, ?, ?, ?)", sessionId, userId, name, kind,
                body.length() > 2000 ? body.substring(0, 2000) : body);
    }

    // ------------------------------------------------------------------ helpers
    private void requireAccess(Map<String, Object> s, User me, String email) {
        Object courseId = s.get("course_id");
        if (courseId != null && enrollments.findActiveByUserEmailAndCourseId(email, ((Number) courseId).longValue()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enrol in the course to join this live class");
        }
        int price = ((Number) s.get("price_coins")).intValue();
        if (price > 0) {
            Integer has = jdbc.queryForObject("SELECT COUNT(*) FROM live_tickets WHERE session_id = ? AND user_id = ?", Integer.class, s.get("id"), me.getId());
            if (has == null || has == 0) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "This live class needs a ticket (" + price + " coins)");
        }
    }

    private void requireHost(Map<String, Object> s, String email) {
        User me = user(email);
        if (((Number) s.get("host_id")).longValue() != me.getId() && !isAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the teacher can do this");
    }

    private static boolean isAdmin() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> "courses.manage_all".equals(g.getAuthority()));
    }

    private Map<String, Object> row(Long id) {
        return jdbc.queryForList("SELECT s.*, u.full_name host_name, c.title course_title FROM live_sessions s JOIN users u ON u.id = s.host_id "
                + "LEFT JOIN courses c ON c.id = s.course_id WHERE s.id = ?", id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Live class not found"));
    }

    private SessionView view(Map<String, Object> s, User me) {
        long id = ((Number) s.get("id")).longValue();
        Integer ticket = jdbc.queryForObject("SELECT COUNT(*) FROM live_tickets WHERE session_id = ? AND user_id = ?", Integer.class, id, me.getId());
        Integer attended = jdbc.queryForObject("SELECT COUNT(DISTINCT user_id) FROM live_attendance WHERE session_id = ?", Integer.class, id);
        return new SessionView(id, ((Number) s.get("host_id")).longValue(), (String) s.get("host_name"),
                s.get("course_id") == null ? null : ((Number) s.get("course_id")).longValue(), (String) s.get("course_title"), (String) s.get("title"),
                (String) s.get("description"), ts(s.get("scheduled_at")), (Integer) s.get("duration_minutes"), (String) s.get("status"),
                ts(s.get("started_at")), ts(s.get("ended_at")), ((Number) s.get("price_coins")).intValue(), ((Number) s.get("host_id")).longValue() == me.getId(),
                ticket != null && ticket > 0, hub == null ? 0 : hub.online(TenantContext.code(), id), attended == null ? 0 : attended);
    }

    private static LocalDateTime ts(Object o) {
        if (o == null) return null;
        if (o instanceof LocalDateTime l) return l;
        if (o instanceof java.sql.Timestamp t) return t.toLocalDateTime();
        return null;
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
