package com.elearning.tutor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.coins.CoinLedger;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.ClassLevel;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Tutor marketplace. Tutors advertise extra lessons (subjects, classes, online or in person, area, rate). Learners or
 * parents send a request with their name, phone and the reason. To accept, a tutor spends one acceptance credit; then
 * the phone number is shown and they arrange the lessons and payment between themselves. Credits are bought in
 * packages with coins (e.g. 5 coins = 10 students) — that is the platform's income from tutoring.
 */
@Service
public class TutorService {
    private static final int REQUESTS_PER_HOUR = 8;
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final CoinLedger ledger;
    private final NotificationService notifications;
    private final StorageService storage;
    private final Map<String, List<Long>> recentByIp = new ConcurrentHashMap<>();

    public TutorService(JdbcTemplate jdbc, UserRepository users, CoinLedger ledger, NotificationService notifications, StorageService storage) {
        this.jdbc = jdbc;
        this.users = users;
        this.ledger = ledger;
        this.notifications = notifications;
        this.storage = storage;
    }

    public record ProfileRequest(@NotBlank @Size(max = 150) String headline, @Size(max = 4000) String bio, @NotBlank @Size(max = 500) String subjects,
                                 @Size(max = 300) String classLevels, @Pattern(regexp = "ONLINE|IN_PERSON|BOTH") String mode, @Size(max = 120) String location,
                                 @Size(max = 80) String rateText, @Min(0) @Max(60) Integer experienceYears, @Size(max = 500) String qualifications, Boolean active) {
    }

    public record Tutor(Long userId, String name, String avatarUrl, String headline, String bio, List<String> subjects, List<String> classLevels,
                        List<String> classLabels, String mode, String location, String rateText, Integer experienceYears, String qualifications,
                        boolean active, int acceptedTotal, LocalDateTime since) {
    }

    public record MyTutoring(Tutor profile, int credits, int newRequests, List<Request> requests, List<Package> packages, long coinBalance) {
    }

    public record Request(Long id, String name, String phone, String email, String subject, String classLevel, String classLabel, String reason,
                          String status, LocalDateTime createdAt, LocalDateTime decidedAt, boolean contactVisible) {
    }

    public record StudentRequest(Long id, Long tutorId, String tutorName, String subject, String status, LocalDateTime createdAt, String tutorPhone) {
    }

    public record NewRequest(@NotBlank @Size(max = 100) String name, @NotBlank @Pattern(regexp = "^[+0-9 ()-]{7,20}$", message = "Enter a valid phone number") String phone,
                             @Email @Size(max = 150) String email, @NotBlank @Size(max = 120) String subject, @Size(max = 20) String classLevel,
                             @NotBlank @Size(min = 10, max = 2000) String reason) {
    }

    public record Package(Long id, String name, int coins, int acceptances, boolean active, int sortOrder) {
    }

    public record PackageRequest(@NotBlank @Size(max = 80) String name, @Min(1) int coins, @Min(1) int acceptances, Boolean active, Integer sortOrder) {
    }

    // ------------------------------------------------------------------ public directory
    public List<Tutor> search(String q, String subject, String classLevel, String mode, String location) {
        StringBuilder sql = new StringBuilder("SELECT t.*, u.full_name, u.avatar_key FROM tutor_profiles t JOIN users u ON u.id = t.user_id "
                + "WHERE t.active = 1 AND u.status = 'ACTIVE'");
        List<Object> args = new ArrayList<>();
        if (notBlank(q)) { sql.append(" AND (LOWER(t.headline) LIKE ? OR LOWER(t.subjects) LIKE ? OR LOWER(u.full_name) LIKE ? OR LOWER(t.bio) LIKE ?)"); String l = like(q); args.addAll(List.of(l, l, l, l)); }
        if (notBlank(subject)) { sql.append(" AND LOWER(t.subjects) LIKE ?"); args.add(like(subject)); }
        if (notBlank(classLevel)) { sql.append(" AND CONCAT(',', t.class_levels, ',') LIKE ?"); args.add("%," + classLevel.trim().toUpperCase(Locale.ROOT) + ",%"); }
        if (notBlank(mode) && !"BOTH".equals(mode)) { sql.append(" AND (t.mode = ? OR t.mode = 'BOTH')"); args.add(mode); }
        if (notBlank(location)) { sql.append(" AND LOWER(t.location) LIKE ?"); args.add(like(location)); }
        sql.append(" ORDER BY t.accepted_total DESC, t.updated_at DESC LIMIT 100");
        return jdbc.query(sql.toString(), (rs, i) -> tutor(rs), args.toArray());
    }

    public Tutor get(Long userId) {
        return jdbc.query("SELECT t.*, u.full_name, u.avatar_key FROM tutor_profiles t JOIN users u ON u.id = t.user_id WHERE t.user_id = ?", (rs, i) -> tutor(rs), userId)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Tutor not found"));
    }

    /** Anyone (even without an account) can ask a tutor for lessons; a few per hour per address. */
    @Transactional
    public Map<String, Object> request(Long tutorId, NewRequest r, String email, String ip) {
        Tutor t = get(tutorId);
        if (!t.active()) throw new ResponseStatusException(HttpStatus.CONFLICT, "This tutor is not taking new students right now");
        long now = System.currentTimeMillis();
        List<Long> times = recentByIp.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayList<>());
        synchronized (times) {
            times.removeIf(x -> now - x > 3_600_000);
            if (times.size() >= REQUESTS_PER_HOUR) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many requests — please try again later");
            times.add(now);
        }
        User me = email == null ? null : users.findByEmail(email).orElse(null);
        if (me != null && me.getId().equals(tutorId)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot request yourself");
        ClassLevel cl = ClassLevel.parse(r.classLevel());
        jdbc.update("INSERT INTO tutor_requests (tutor_id, student_id, name, phone, email, subject, class_level, reason) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                tutorId, me == null ? null : me.getId(), r.name().trim(), r.phone().trim(), blank(r.email()), r.subject().trim(), cl == null ? null : cl.name(), r.reason().trim());
        users.findById(tutorId).ifPresent(u -> notifications.notify(u, NotificationType.INVITATION, "New student request: " + r.subject().trim(),
                r.name().trim() + (cl == null ? "" : " (" + cl.label() + ")") + " — open My tutoring to accept.", "/tutor"));
        return Map.of("sent", true, "tutor", t.name());
    }

    @Transactional(readOnly = true)
    public List<StudentRequest> myRequests(String email) {
        User me = user(email);
        return jdbc.query("SELECT r.id, r.tutor_id, u.full_name, r.subject, r.status, r.created_at, u.phone FROM tutor_requests r JOIN users u ON u.id = r.tutor_id "
                        + "WHERE r.student_id = ? ORDER BY r.id DESC",
                (rs, i) -> new StudentRequest(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toLocalDateTime(),
                        "ACCEPTED".equals(rs.getString(5)) ? rs.getString(7) : null), me.getId());
    }

    // ------------------------------------------------------------------ the tutor's side
    @Transactional(readOnly = true)
    public MyTutoring mine(String email) {
        User me = user(email);
        Tutor profile = jdbc.query("SELECT t.*, u.full_name, u.avatar_key FROM tutor_profiles t JOIN users u ON u.id = t.user_id WHERE t.user_id = ?",
                (rs, i) -> tutor(rs), me.getId()).stream().findFirst().orElse(null);
        int credits = profile == null ? 0 : jdbc.queryForObject("SELECT credits FROM tutor_profiles WHERE user_id = ?", Integer.class, me.getId());
        List<Request> requests = profile == null ? List.of() : jdbc.query("SELECT * FROM tutor_requests WHERE tutor_id = ? ORDER BY FIELD(status, 'NEW', 'ACCEPTED', 'DECLINED'), id DESC LIMIT 200",
                (rs, i) -> {
                    boolean visible = "ACCEPTED".equals(rs.getString("status"));
                    return new Request(rs.getLong("id"), rs.getString("name"), visible ? rs.getString("phone") : mask(rs.getString("phone")),
                            visible ? rs.getString("email") : null, rs.getString("subject"), rs.getString("class_level"), ClassLevel.labelOf(rs.getString("class_level")),
                            rs.getString("reason"), rs.getString("status"), rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toLocalDateTime(), visible);
                }, me.getId());
        int fresh = (int) requests.stream().filter(r -> r.status().equals("NEW")).count();
        return new MyTutoring(profile, credits, fresh, requests, packages(true), ledger.wallet(me.getId()).total());
    }

    @Transactional
    public Tutor saveProfile(String email, ProfileRequest r) {
        User me = user(email);
        String levels = r.classLevels() == null ? null : String.join(",", Arrays.stream(r.classLevels().split("[,\\s]+")).filter(s -> !s.isBlank())
                .map(s -> ClassLevel.parse(s).name()).distinct().toList());
        String subjects = String.join(", ", Arrays.stream(r.subjects().split(",")).map(String::trim).filter(s -> !s.isEmpty()).distinct().toList());
        jdbc.update("INSERT INTO tutor_profiles (user_id, headline, bio, subjects, class_levels, mode, location, rate_text, experience_years, qualifications, active) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE headline = VALUES(headline), bio = VALUES(bio), subjects = VALUES(subjects), "
                        + "class_levels = VALUES(class_levels), mode = VALUES(mode), location = VALUES(location), rate_text = VALUES(rate_text), "
                        + "experience_years = VALUES(experience_years), qualifications = VALUES(qualifications), active = VALUES(active), updated_at = NOW(6)",
                me.getId(), r.headline().trim(), blank(r.bio()), subjects, levels == null || levels.isBlank() ? null : levels, r.mode() == null ? "BOTH" : r.mode(),
                blank(r.location()), blank(r.rateText()), r.experienceYears(), blank(r.qualifications()), r.active() == null || r.active());
        return get(me.getId());
    }

    /** Spend coins on a package of acceptance credits; the coins are the platform's income. */
    @Transactional
    public MyTutoring buyPackage(String email, Long packageId) {
        User me = user(email);
        requireProfile(me.getId());
        Package p = packages(true).stream().filter(x -> x.id().equals(packageId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That package is not available"));
        String ref = "TUTOR-" + me.getId() + "-" + System.currentTimeMillis();
        ledger.debit(me.getId(), p.coins(), "TUTOR_PACKAGE", ref, p.name() + ": accept " + p.acceptances() + " students");
        ledger.platform(p.coins(), "TUTOR_PACKAGE", ref, p.name() + " bought by " + me.getFullName());
        jdbc.update("UPDATE tutor_profiles SET credits = credits + ?, updated_at = NOW(6) WHERE user_id = ?", p.acceptances(), me.getId());
        return mine(email);
    }

    /** Accepting uses one credit and shows the student's phone number. */
    @Transactional
    public Request accept(String email, Long requestId) {
        User me = user(email);
        Map<String, Object> r = requestRow(me.getId(), requestId);
        if (!"NEW".equals(r.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already " + String.valueOf(r.get("status")).toLowerCase());
        int n = jdbc.update("UPDATE tutor_profiles SET credits = credits - 1, accepted_total = accepted_total + 1, updated_at = NOW(6) WHERE user_id = ? AND credits > 0", me.getId());
        if (n == 0) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "You have no acceptance credits left. Buy a package to accept this student.");
        jdbc.update("UPDATE tutor_requests SET status = 'ACCEPTED', decided_at = NOW(6) WHERE id = ?", requestId);
        Object sid = r.get("student_id");
        if (sid != null) users.findById(((Number) sid).longValue()).ifPresent(u -> notifications.notify(u, NotificationType.INVITATION,
                me.getFullName() + " accepted your request", "They will contact you on " + r.get("phone") + " to arrange your lessons." + (me.getPhone() == null ? "" : " Their number: " + me.getPhone()), "/tutors?mine=1"));
        return mine(email).requests().stream().filter(x -> x.id().equals(requestId)).findFirst().orElseThrow();
    }

    @Transactional
    public Request decline(String email, Long requestId) {
        User me = user(email);
        Map<String, Object> r = requestRow(me.getId(), requestId);
        if (!"NEW".equals(r.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already decided");
        jdbc.update("UPDATE tutor_requests SET status = 'DECLINED', decided_at = NOW(6) WHERE id = ?", requestId);
        return mine(email).requests().stream().filter(x -> x.id().equals(requestId)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ packages (owner)
    public List<Package> packages(boolean activeOnly) {
        return jdbc.query("SELECT id, name, coins, acceptances, active, sort_order FROM tutor_packages " + (activeOnly ? "WHERE active = 1 " : "") + "ORDER BY sort_order, coins",
                (rs, i) -> new Package(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getBoolean(5), rs.getInt(6)));
    }

    @Transactional
    public Package savePackage(Long id, PackageRequest r) {
        if (id == null) {
            jdbc.update("INSERT INTO tutor_packages (name, coins, acceptances, active, sort_order) VALUES (?, ?, ?, ?, ?)", r.name().trim(), r.coins(), r.acceptances(),
                    r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE tutor_packages SET name = ?, coins = ?, acceptances = ?, active = ?, sort_order = ? WHERE id = ?", r.name().trim(), r.coins(), r.acceptances(),
                    r.active() == null || r.active(), r.sortOrder() == null ? 0 : r.sortOrder(), id);
        }
        Long fid = id;
        return packages(false).stream().filter(p -> p.id().equals(fid)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ helpers
    private Map<String, Object> requestRow(Long tutorId, Long requestId) {
        return jdbc.queryForList("SELECT * FROM tutor_requests WHERE id = ? AND tutor_id = ?", requestId, tutorId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Request not found"));
    }

    private void requireProfile(Long userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM tutor_profiles WHERE user_id = ?", Integer.class, userId);
        if (n == null || n == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Create your tutor profile first");
    }

    private Tutor tutor(java.sql.ResultSet rs) throws java.sql.SQLException {
        List<String> levels = rs.getString("class_levels") == null ? List.of() : Arrays.asList(rs.getString("class_levels").split(","));
        String avatar = rs.getString("avatar_key");
        return new Tutor(rs.getLong("user_id"), rs.getString("full_name"), avatar == null ? null : storage.publicUrl(avatar), rs.getString("headline"), rs.getString("bio"),
                Arrays.stream(rs.getString("subjects").split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList(), levels,
                levels.stream().map(ClassLevel::labelOf).toList(), rs.getString("mode"), rs.getString("location"), rs.getString("rate_text"),
                (Integer) rs.getObject("experience_years"), rs.getString("qualifications"), rs.getBoolean("active"), rs.getInt("accepted_total"),
                rs.getTimestamp("created_at").toLocalDateTime());
    }

    private static String mask(String phone) {
        if (phone == null) return null;
        String d = phone.replaceAll("\\s", "");
        return d.length() <= 4 ? "••••" : d.substring(0, Math.min(3, d.length() - 2)) + "•••••" + d.substring(d.length() - 2);
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String like(String s) { return "%" + s.trim().toLowerCase(Locale.ROOT) + "%"; }
}
