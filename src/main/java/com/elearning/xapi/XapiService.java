package com.elearning.xapi;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.enrollment.dto.EnrollmentDtos;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.integration.core.SecretBox;
import com.elearning.integration.webhook.DomainEvent;
import com.elearning.integration.webhook.WebhookDocuments;
import com.elearning.settings.SiteSettingsService;
import com.elearning.tenant.TenantContext;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A small Learning Record Store (xAPI 1.0.3): xAPI and cmi5 packages send statements here; completing or passing the
 * activity completes the lesson. Zivara's own learning events are also recorded as statements and (optionally)
 * forwarded to an external LRS such as Learning Locker, Veracity or SCORM Cloud.
 */
@Service
public class XapiService {
    private static final Logger log = LoggerFactory.getLogger(XapiService.class);
    public static final String VERSION = "1.0.3";
    private static final long TOKEN_SECONDS = 12 * 3600;

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final UserRepository users;
    private final EnrollmentRepository enrollments;
    private final EnrollmentService enrollmentService;
    private final SiteSettingsService settings;
    private final SecretBox secrets;
    private final ThreadPoolTaskExecutor executor;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final byte[] key;

    public XapiService(JdbcTemplate jdbc, JsonMapper json, UserRepository users, EnrollmentRepository enrollments, EnrollmentService enrollmentService,
                       SiteSettingsService settings, SecretBox secrets, @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor,
                       @Value("${app.jwt.secret}") String secret) {
        this.jdbc = jdbc;
        this.json = json;
        this.users = users;
        this.enrollments = enrollments;
        this.enrollmentService = enrollmentService;
        this.settings = settings;
        this.secrets = secrets;
        this.executor = executor;
        this.key = ("xapi:" + secret).getBytes(StandardCharsets.UTF_8);
    }

    /** Who a launched package is allowed to write for. */
    public record Grant(long lessonId, long userId, String registration) {
    }

    public record Forwarding(boolean enabled, String endpoint, String username, boolean hasPassword, String lastError, long sentTotal) {
    }

    public record StatementRow(String id, Long userId, String userName, Long lessonId, Long courseId, String verb, String object, BigDecimal scoreScaled,
                               Boolean success, Boolean completion, String source, LocalDateTime storedAt) {
    }

    // ------------------------------------------------------------------ credentials for launched content
    public String token(long lessonId, long userId, String registration) {
        long exp = Instant.now().getEpochSecond() + TOKEN_SECONDS;
        String payload = lessonId + "." + userId + "." + registration + "." + exp + "." + TenantContext.code();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + sign(payload);
    }

    /** "Basic base64(token:)" as used in the launch URL and the cmi5 fetch response. */
    public String basicAuth(String token) {
        return "Basic " + Base64.getEncoder().encodeToString((token + ":").getBytes(StandardCharsets.UTF_8));
    }

    public Grant verify(String authorization) {
        try {
            String token;
            if (authorization != null && authorization.startsWith("Basic ")) {
                String decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()), StandardCharsets.UTF_8);
                token = decoded.contains(":") ? decoded.substring(0, decoded.indexOf(':')) : decoded;
            } else return null;
            int dot = token.lastIndexOf('.');
            String payload = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8), token.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) return null;
            String[] p = payload.split("\\.");
            if (p.length != 5 || Long.parseLong(p[3]) < Instant.now().getEpochSecond() || !p[4].equals(TenantContext.code())) return null;
            return new Grant(Long.parseLong(p[0]), Long.parseLong(p[1]), p[2]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Grant require(String authorization) {
        Grant g = verify(authorization);
        if (g == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired xAPI credentials");
        return g;
    }

    // ------------------------------------------------------------------ statements
    /** Stores one statement or an array; returns the ids. */
    @Transactional
    public List<String> save(Grant g, JsonNode body, String forcedId) {
        List<JsonNode> list = new ArrayList<>();
        if (body.isArray()) body.forEach(list::add); else list.add(body);
        List<String> ids = new ArrayList<>();
        boolean completed = false;
        Long courseId = jdbc.query("SELECT s.course_id FROM lessons l JOIN course_sections s ON s.id = l.section_id WHERE l.id = ?",
                rs -> rs.next() ? rs.getLong(1) : null, g.lessonId());
        for (JsonNode n : list) {
            if (!n.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A statement must be a JSON object");
            ObjectNode st = (ObjectNode) n;
            String id = forcedId != null ? forcedId : st.path("id").asString(null);
            if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
            st.put("id", id);
            if (!st.has("actor") || !st.has("verb") || !st.has("object")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "actor, verb and object are required");
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM xapi_statements WHERE id = ?", Integer.class, id);
            if (exists != null && exists > 0) { ids.add(id); continue; }
            String now = Instant.now().toString();
            if (!st.has("timestamp")) st.put("timestamp", now);
            st.put("stored", now);
            st.put("version", VERSION);
            insert(id, g.userId(), g.lessonId(), courseId, st, "CONTENT", g.registration());
            String verb = st.path("verb").path("id").asString("");
            JsonNode result = st.path("result");
            if (verb.endsWith("/completed") || verb.endsWith("/passed") || result.path("completion").asBoolean(false) && result.path("success").asBoolean(true)) completed = true;
            ids.add(id);
        }
        if (completed) markComplete(g);
        return ids;
    }

    private void markComplete(Grant g) {
        jdbc.update("UPDATE scorm_registrations SET completed = 1, status = 'completed', updated_at = NOW(6) WHERE lesson_id = ? AND user_id = ?", g.lessonId(), g.userId());
        jdbc.update("INSERT IGNORE INTO scorm_registrations (lesson_id, user_id, status, completed, updated_at, registration_id) VALUES (?, ?, 'completed', 1, NOW(6), ?)",
                g.lessonId(), g.userId(), g.registration());
        User u = users.findById(g.userId()).orElse(null);
        Long courseId = jdbc.query("SELECT s.course_id FROM lessons l JOIN course_sections s ON s.id = l.section_id WHERE l.id = ?", rs -> rs.next() ? rs.getLong(1) : null, g.lessonId());
        if (u != null && courseId != null && enrollments.findActiveByUserEmailAndCourseId(u.getEmail(), courseId).isPresent()) {
            try { enrollmentService.updateProgress(g.lessonId(), u.getEmail(), new EnrollmentDtos.ProgressRequest(true, null)); }
            catch (RuntimeException e) { log.debug("xAPI completion not applied: {}", e.getMessage()); }
        }
    }

    @Transactional(readOnly = true)
    public JsonNode get(Grant g, String statementId, String verb, String activity, String registration, int limit) {
        if (statementId != null) {
            String s = jdbc.query("SELECT statement_json FROM xapi_statements WHERE id = ? AND user_id = ?", rs -> rs.next() ? rs.getString(1) : null, statementId, g.userId());
            if (s == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such statement");
            return json.readTree(s);
        }
        StringBuilder sql = new StringBuilder("SELECT statement_json FROM xapi_statements WHERE user_id = ? AND lesson_id = ?");
        List<Object> args = new ArrayList<>(List.of(g.userId(), g.lessonId()));
        if (verb != null) { sql.append(" AND verb_id = ?"); args.add(verb); }
        if (activity != null) { sql.append(" AND object_id = ?"); args.add(activity); }
        if (registration != null) { sql.append(" AND registration = ?"); args.add(registration); }
        sql.append(" ORDER BY stored_at DESC LIMIT ").append(Math.min(Math.max(limit, 1), 500));
        ObjectNode out = json.createObjectNode();
        ArrayNode arr = out.putArray("statements");
        jdbc.query(sql.toString(), rs -> { arr.add(json.readTree(rs.getString(1))); }, args.toArray());
        out.put("more", "");
        return out;
    }

    // ------------------------------------------------------------------ state API
    private static String agentKey(Grant g) { return "user:" + g.userId(); }

    public String getState(Grant g, String activityId, String stateId, String registration) {
        return jdbc.query("SELECT document FROM xapi_state WHERE agent_key = ? AND activity_id = ? AND state_id = ? AND (registration <=> ?) ORDER BY id DESC LIMIT 1",
                rs -> rs.next() ? rs.getString(1) : null, agentKey(g), activityId, stateId, registration);
    }

    public List<String> stateIds(Grant g, String activityId, String registration) {
        return jdbc.queryForList("SELECT DISTINCT state_id FROM xapi_state WHERE agent_key = ? AND activity_id = ? AND (registration <=> ?)", String.class, agentKey(g), activityId, registration);
    }

    @Transactional
    public void putState(Grant g, String activityId, String stateId, String registration, String contentType, String document, boolean merge) {
        if (document != null && document.length() > 4_000_000) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "State document too large");
        String doc = document;
        if (merge) {
            String old = getState(g, activityId, stateId, registration);
            if (old != null) {
                try {
                    JsonNode a = json.readTree(old), b = json.readTree(document);
                    if (a.isObject() && b.isObject()) { ((ObjectNode) a).setAll((ObjectNode) b); doc = json.writeValueAsString(a); }
                } catch (RuntimeException ignored) { }
            }
        }
        deleteState(g, activityId, stateId, registration);
        jdbc.update("INSERT INTO xapi_state (activity_id, agent_key, state_id, registration, content_type, document) VALUES (?, ?, ?, ?, ?, ?)",
                activityId, agentKey(g), stateId, registration, contentType, doc);
    }

    @Transactional
    public void deleteState(Grant g, String activityId, String stateId, String registration) {
        if (stateId == null) jdbc.update("DELETE FROM xapi_state WHERE agent_key = ? AND activity_id = ? AND (registration <=> ?)", agentKey(g), activityId, registration);
        else jdbc.update("DELETE FROM xapi_state WHERE agent_key = ? AND activity_id = ? AND state_id = ? AND (registration <=> ?)", agentKey(g), activityId, stateId, registration);
    }

    /** cmi5: the LMS writes LMS.LaunchData before the AU starts. */
    @Transactional
    public void writeCmi5LaunchData(Grant g, String activityId, String returnUrl) {
        ObjectNode d = json.createObjectNode();
        ObjectNode ctx = d.putObject("contextTemplate");
        ctx.putObject("extensions").put("https://w3id.org/xapi/cmi5/context/extensions/sessionid", UUID.randomUUID().toString());
        d.put("launchMode", "Normal");
        d.put("moveOn", "CompletedOrPassed");
        if (returnUrl != null) d.put("returnURL", returnUrl);
        putState(g, activityId, "LMS.LaunchData", g.registration(), "application/json", json.writeValueAsString(d), false);
    }

    // ------------------------------------------------------------------ Zivara's own events → statements (+ forwarding)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDomainEvent(DomainEvent e) {
        try {
            ObjectNode st = statementFor(e);
            if (st == null) return;
            executor.execute(() -> {
                try { record(st); } catch (RuntimeException ex) { log.debug("xAPI record failed: {}", ex.getMessage()); }
            });
        } catch (RuntimeException ex) {
            log.debug("xAPI mapping failed for {}: {}", e.event(), ex.getMessage());
        }
    }

    /** Records a scored activity result (e.g. an interactive activity) as an xAPI statement, after the transaction commits. */
    public void recordResult(Long userId, String email, String name, Long courseId, Long lessonId, String title, double scaled, boolean passed) {
        ObjectNode st = statement(userId, email, name, passed ? "http://adlnet.gov/expapi/verbs/passed" : "http://adlnet.gov/expapi/verbs/failed", passed ? "passed" : "failed",
                settings.get().publicUrl() + "/courses/" + courseId + "/lessons/" + lessonId, title, "http://adlnet.gov/expapi/activities/lesson", scaled, passed, true, courseId, lessonId);
        com.elearning.common.util.TransactionUtils.afterCommit(() -> executor.execute(() -> {
            try { record(st); } catch (RuntimeException ex) { log.debug("xAPI record failed: {}", ex.getMessage()); }
        }));
    }

    private ObjectNode statementFor(DomainEvent e) {
        String base = settings.get().publicUrl();
        return switch (e.event()) {
            case LessonCompleted -> {
                if (!(e.document() instanceof WebhookDocuments.LessonProgressDocument d)) yield null;
                yield statement(d.userId(), d.userEmail(), d.userName(), "http://adlnet.gov/expapi/verbs/completed", "completed",
                        base + "/courses/" + d.courseId() + "/lessons/" + d.lessonId(), d.lessonTitle(), "http://adlnet.gov/expapi/activities/lesson", null, null, true, d.courseId(), d.lessonId());
            }
            case AttemptSubmitted -> {
                if (!(e.document() instanceof WebhookDocuments.AttemptDocument d)) yield null;
                yield statement(d.userId(), d.userEmail(), d.userName(), d.passed() ? "http://adlnet.gov/expapi/verbs/passed" : "http://adlnet.gov/expapi/verbs/failed",
                        d.passed() ? "passed" : "failed", base + "/assessments/" + d.assessmentId(), d.assessmentTitle(), "http://adlnet.gov/expapi/activities/assessment",
                        d.percent() / 100.0, d.passed(), true, d.courseId(), null);
            }
            default -> null;
        };
    }

    private ObjectNode statement(Long userId, String email, String name, String verbId, String verbWord, String objectId, String objectName, String type,
                                 Double scaled, Boolean success, Boolean completion, Long courseId, Long lessonId) {
        ObjectNode st = json.createObjectNode();
        st.put("id", UUID.randomUUID().toString());
        ObjectNode actor = st.putObject("actor");
        actor.put("objectType", "Agent");
        actor.put("name", name == null ? "" : name);
        actor.put("mbox", "mailto:" + email);
        ObjectNode verb = st.putObject("verb");
        verb.put("id", verbId);
        verb.putObject("display").put("en-US", verbWord);
        ObjectNode obj = st.putObject("object");
        obj.put("objectType", "Activity");
        obj.put("id", objectId);
        ObjectNode def = obj.putObject("definition");
        def.putObject("name").put("en-US", objectName == null ? objectId : objectName);
        def.put("type", type);
        if (scaled != null || success != null || completion != null) {
            ObjectNode res = st.putObject("result");
            if (scaled != null) res.putObject("score").put("scaled", Math.round(scaled * 10000) / 10000.0);
            if (success != null) res.put("success", success);
            if (completion != null) res.put("completion", completion);
        }
        st.put("timestamp", Instant.now().toString());
        st.put("version", VERSION);
        st.putObject("context").put("platform", settings.get().siteName());
        st.put("_userId", userId);
        if (courseId != null) st.put("_courseId", courseId);
        if (lessonId != null) st.put("_lessonId", lessonId);
        return st;
    }

    private void record(ObjectNode st) {
        Long userId = st.has("_userId") ? st.get("_userId").asLong() : null;
        Long courseId = st.has("_courseId") ? st.get("_courseId").asLong() : null;
        Long lessonId = st.has("_lessonId") ? st.get("_lessonId").asLong() : null;
        st.remove("_userId"); st.remove("_courseId"); st.remove("_lessonId");
        st.put("stored", Instant.now().toString());
        insert(st.path("id").asString(), userId, lessonId, courseId, st, "ZIVARA", null);
        forward(st);
    }

    private void forward(ObjectNode st) {
        Map<String, Object> f = jdbc.queryForMap("SELECT enabled, endpoint, username, password_enc FROM xapi_forwarding WHERE id = 1");
        if (!Boolean.TRUE.equals(f.get("enabled")) && !Integer.valueOf(1).equals(f.get("enabled"))) return;
        String endpoint = (String) f.get("endpoint");
        if (endpoint == null || endpoint.isBlank()) return;
        String pass = "";
        try { pass = secrets.decrypt((String) f.get("password_enc")); } catch (RuntimeException ignored) { }
        String auth = "Basic " + Base64.getEncoder().encodeToString(((f.get("username") == null ? "" : f.get("username")) + ":" + (pass == null ? "" : pass)).getBytes(StandardCharsets.UTF_8));
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(endpoint.replaceAll("/+$", "") + "/statements"))
                    .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json").header("X-Experience-API-Version", VERSION)
                    .header("Authorization", auth).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(st))).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 == 2) jdbc.update("UPDATE xapi_forwarding SET sent_total = sent_total + 1, last_error = NULL WHERE id = 1");
            else jdbc.update("UPDATE xapi_forwarding SET last_error = ? WHERE id = 1", ("HTTP " + r.statusCode() + " " + r.body()).substring(0, Math.min(500, ("HTTP " + r.statusCode() + " " + r.body()).length())));
        } catch (Exception e) {
            jdbc.update("UPDATE xapi_forwarding SET last_error = ? WHERE id = 1", String.valueOf(e.getMessage()).substring(0, Math.min(500, String.valueOf(e.getMessage()).length())));
        }
    }

    private void insert(String id, Long userId, Long lessonId, Long courseId, ObjectNode st, String source, String registration) {
        JsonNode verb = st.path("verb"), obj = st.path("object"), result = st.path("result");
        String display = verb.path("display").path("en-US").asString(null);
        if (display == null && verb.path("display").isObject() && verb.path("display").size() > 0) display = verb.path("display").values().iterator().next().asString();
        String objName = obj.path("definition").path("name").path("en-US").asString(null);
        JsonNode actor = st.path("actor");
        String actorText = actor.path("mbox").asString(actor.path("account").path("name").asString(actor.path("name").asString(null)));
        jdbc.update("INSERT INTO xapi_statements (id, user_id, lesson_id, course_id, actor, verb_id, verb_display, object_id, object_name, registration, score_scaled, success, completion, source, statement_json) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, userId, lessonId, courseId, clip(actorText, 255), clip(verb.path("id").asString(""), 255), clip(display, 120), clip(obj.path("id").asString(null), 500),
                clip(objName, 255), registration != null ? registration : clip(st.path("context").path("registration").asString(null), 36),
                result.path("score").has("scaled") ? BigDecimal.valueOf(result.path("score").path("scaled").asDouble()) : null,
                result.has("success") ? result.path("success").asBoolean() : null, result.has("completion") ? result.path("completion").asBoolean() : null,
                source, json.writeValueAsString(st));
    }

    // ------------------------------------------------------------------ admin
    public Forwarding forwarding() {
        return jdbc.queryForObject("SELECT enabled, endpoint, username, password_enc, last_error, sent_total FROM xapi_forwarding WHERE id = 1",
                (rs, i) -> new Forwarding(rs.getBoolean(1), rs.getString(2), rs.getString(3), rs.getString(4) != null, rs.getString(5), rs.getLong(6)));
    }

    @Transactional
    public Forwarding saveForwarding(boolean enabled, String endpoint, String username, String password) {
        if (enabled && (endpoint == null || !endpoint.matches("^https?://.+"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the LRS endpoint (https://…/xapi)");
        jdbc.update("UPDATE xapi_forwarding SET enabled = ?, endpoint = ?, username = ?, updated_at = NOW(6) WHERE id = 1", enabled, endpoint, username);
        if (password != null) jdbc.update("UPDATE xapi_forwarding SET password_enc = ? WHERE id = 1", password.isBlank() ? null : secrets.encrypt(password));
        return forwarding();
    }

    public List<StatementRow> recent(Long userId, Long courseId, int limit) {
        StringBuilder sql = new StringBuilder("SELECT x.id, x.user_id, u.full_name, x.lesson_id, x.course_id, COALESCE(x.verb_display, x.verb_id), COALESCE(x.object_name, x.object_id), "
                + "x.score_scaled, x.success, x.completion, x.source, x.stored_at FROM xapi_statements x LEFT JOIN users u ON u.id = x.user_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (userId != null) { sql.append(" AND x.user_id = ?"); args.add(userId); }
        if (courseId != null) { sql.append(" AND x.course_id = ?"); args.add(courseId); }
        sql.append(" ORDER BY x.stored_at DESC LIMIT ").append(Math.min(Math.max(limit, 1), 500));
        return jdbc.query(sql.toString(), (rs, i) -> new StatementRow(rs.getString(1), (Long) rs.getObject(2), rs.getString(3), (Long) rs.getObject(4), (Long) rs.getObject(5),
                rs.getString(6), rs.getString(7), rs.getBigDecimal(8), (Boolean) rs.getObject(9), (Boolean) rs.getObject(10), rs.getString(11), rs.getTimestamp(12).toLocalDateTime()), args.toArray());
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String clip(String s, int max) {
        return s == null ? null : s.length() <= max ? s : s.substring(0, max);
    }
}
