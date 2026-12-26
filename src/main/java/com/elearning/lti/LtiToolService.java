package com.elearning.lti;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.auth.dto.AuthResponse;
import com.elearning.auth.service.AuthService;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.repository.CourseRepository;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.AccessGranter;
import com.elearning.integration.webhook.DomainEvent;
import com.elearning.integration.webhook.WebhookDocuments;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.settings.SiteSettingsService;
import com.elearning.tenant.TenantContext;
import com.elearning.user.dto.AccountDtos;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.user.service.UserService;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.json.JsonMapper;

/**
 * Zivara as an LTI 1.3 tool: an LMS (Moodle, Canvas, Blackboard, Brightspace…) launches a Zivara course with single
 * sign-on, teachers pick courses with Deep Linking, and progress / exam marks go back to the LMS gradebook (AGS).
 */
@Service
public class LtiToolService {
    private static final Logger log = LoggerFactory.getLogger(LtiToolService.class);
    static final String C = "https://purl.imsglobal.org/spec/lti/claim/";
    static final String DL = "https://purl.imsglobal.org/spec/lti-dl/claim/";
    static final String AGS = "https://purl.imsglobal.org/spec/lti-ags/claim/endpoint";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final LtiKeys keys;
    private final UserRepository users;
    private final UserService userService;
    private final RoleRepository roles;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final AccessGranter granter;
    private final AuthService auth;
    private final SiteSettingsService settings;
    private final JsonMapper json;
    private final ThreadPoolTaskExecutor executor;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String, Pending> logins = new ConcurrentHashMap<>();
    private final Map<String, DeepLink> deepLinks = new ConcurrentHashMap<>();
    private final Map<Long, Token> agsTokens = new ConcurrentHashMap<>();

    public LtiToolService(JdbcTemplate jdbc, LtiKeys keys, UserRepository users, UserService userService, RoleRepository roles, CourseRepository courses,
                          EnrollmentRepository enrollments, AccessGranter granter, AuthService auth, SiteSettingsService settings, JsonMapper json,
                          @Qualifier("integrationExecutor") ThreadPoolTaskExecutor executor) {
        this.jdbc = jdbc;
        this.keys = keys;
        this.users = users;
        this.userService = userService;
        this.roles = roles;
        this.courses = courses;
        this.enrollments = enrollments;
        this.granter = granter;
        this.auth = auth;
        this.settings = settings;
        this.json = json;
        this.executor = executor;
    }

    record Pending(long platformId, String nonce, String tenant, long at) {
    }

    record DeepLink(long platformId, String deploymentId, String returnUrl, String data, String tenant, long at) {
    }

    private record Token(String value, long expiresAt) {
    }

    public record Platform(Long id, String name, String issuer, String clientId, String deploymentIds, String authLoginUrl, String authTokenUrl, String jwksUrl,
                           boolean active, String lastLaunchAt) {
    }

    public record PlatformRequest(@NotBlank @Size(max = 120) String name, @NotBlank @Pattern(regexp = "^https?://.+") String issuer, @NotBlank @Size(max = 200) String clientId,
                                  @Size(max = 500) String deploymentIds, @NotBlank @Pattern(regexp = "^https?://.+") String authLoginUrl,
                                  @Pattern(regexp = "^$|^https?://.+") String authTokenUrl, @NotBlank @Pattern(regexp = "^https?://.+") String jwksUrl, Boolean active) {
    }

    /** What happened at /lti/launch: a page to send the browser to. */
    public record LaunchResult(String redirectUrl, String autoPostUrl, Map<String, String> fields) {
    }

    public record DeepLinkCourse(Long id, String title, String thumbnailUrl, String classLevel) {
    }

    // ------------------------------------------------------------------ platforms (admin)
    public List<Platform> platforms() {
        return jdbc.query("SELECT * FROM lti_platforms ORDER BY name", (rs, i) -> new Platform(rs.getLong("id"), rs.getString("name"), rs.getString("issuer"),
                rs.getString("client_id"), rs.getString("deployment_ids"), rs.getString("auth_login_url"), rs.getString("auth_token_url"), rs.getString("jwks_url"),
                rs.getBoolean("active"), rs.getTimestamp("last_launch_at") == null ? null : String.valueOf(rs.getTimestamp("last_launch_at"))));
    }

    @Transactional
    public Platform save(Long id, PlatformRequest r) {
        if (id == null) {
            jdbc.update("INSERT INTO lti_platforms (name, issuer, client_id, deployment_ids, auth_login_url, auth_token_url, jwks_url, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    r.name().trim(), trim(r.issuer()), r.clientId().trim(), blank(r.deploymentIds()), r.authLoginUrl().trim(), blank(r.authTokenUrl()), r.jwksUrl().trim(), r.active() == null || r.active());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE lti_platforms SET name = ?, issuer = ?, client_id = ?, deployment_ids = ?, auth_login_url = ?, auth_token_url = ?, jwks_url = ?, active = ? WHERE id = ?",
                    r.name().trim(), trim(r.issuer()), r.clientId().trim(), blank(r.deploymentIds()), r.authLoginUrl().trim(), blank(r.authTokenUrl()), r.jwksUrl().trim(), r.active() == null || r.active(), id);
        }
        Long fid = id;
        return platforms().stream().filter(p -> p.id().equals(fid)).findFirst().orElseThrow();
    }

    @Transactional
    public void delete(Long id) {
        jdbc.update("DELETE FROM lti_platforms WHERE id = ?", id);
    }

    // ------------------------------------------------------------------ 1. OIDC login initiation
    public String login(Map<String, String> p, String apiBase) {
        String iss = trim(p.get("iss"));
        String clientId = p.get("client_id");
        Map<String, Object> row = jdbc.queryForList("SELECT * FROM lti_platforms WHERE issuer = ? AND active = 1" + (clientId != null ? " AND client_id = ?" : ""),
                clientId != null ? new Object[]{iss, clientId} : new Object[]{iss}).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "This LMS (" + iss + ") is not registered in Zivara. Add it under LTI & xAPI."));
        String state = random(), nonce = random();
        logins.put(state, new Pending(((Number) row.get("id")).longValue(), nonce, TenantContext.code(), System.currentTimeMillis()));
        cleanup();
        Map<String, String> q = new LinkedHashMap<>();
        q.put("scope", "openid");
        q.put("response_type", "id_token");
        q.put("client_id", (String) row.get("client_id"));
        q.put("redirect_uri", apiBase + "/lti/launch");
        q.put("login_hint", p.getOrDefault("login_hint", ""));
        if (p.get("lti_message_hint") != null) q.put("lti_message_hint", p.get("lti_message_hint"));
        q.put("state", state);
        q.put("nonce", nonce);
        q.put("response_mode", "form_post");
        q.put("prompt", "none");
        String base = (String) row.get("auth_login_url");
        return base + (base.contains("?") ? "&" : "?") + query(q);
    }

    // ------------------------------------------------------------------ 2. launch
    @Transactional
    public LaunchResult launch(String idToken, String state, String apiBase, String ip, String ua) {
        Pending pending = state == null ? null : logins.remove(state);
        if (pending == null || System.currentTimeMillis() - pending.at() > 600_000 || !pending.tenant().equals(TenantContext.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The launch expired or did not start from this LMS. Please launch again.");
        }
        Map<String, Object> pf = jdbc.queryForMap("SELECT * FROM lti_platforms WHERE id = ?", pending.platformId());
        Claims c;
        try {
            c = keys.verify(idToken, (String) pf.get("jwks_url"));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The LMS's signature could not be verified: " + e.getMessage());
        }
        if (!trim((String) pf.get("issuer")).equals(trim(c.getIssuer()))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong issuer");
        Set<String> aud = c.getAudience();
        if (aud == null || !aud.contains((String) pf.get("client_id"))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This launch is for another tool");
        if (!pending.nonce().equals(c.get("nonce", String.class))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Nonce mismatch");
        String deployment = c.get(C + "deployment_id", String.class);
        String allowed = (String) pf.get("deployment_ids");
        if (allowed != null && !allowed.isBlank() && !List.of(allowed.split("[,\\s]+")).contains(deployment)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown deployment " + deployment + " — add it to the LMS connection in Zivara");
        }
        jdbc.update("UPDATE lti_platforms SET last_launch_at = NOW(6) WHERE id = ?", pending.platformId());
        String type = c.get(C + "message_type", String.class);
        boolean instructor = roles(c).stream().anyMatch(r -> r.contains("#Instructor") || r.contains("#Administrator") || r.contains("#ContentDeveloper") || r.endsWith("/Instructor"));
        User user = findOrCreate(c, pending.platformId(), instructor);
        String front = settings.get().publicUrl();

        if ("LtiDeepLinkingRequest".equals(type)) {
            @SuppressWarnings("unchecked") Map<String, Object> dl = c.get(DL + "deep_linking_settings", Map.class);
            String session = random();
            deepLinks.put(session, new DeepLink(pending.platformId(), deployment, (String) dl.get("deep_link_return_url"), (String) dl.get("data"), TenantContext.code(), System.currentTimeMillis()));
            return new LaunchResult(front + "/lti-deeplink?session=" + session, null, null);
        }
        if (!"LtiResourceLinkRequest".equals(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported LTI message: " + type);

        Long courseId = courseId(c);
        String next = "/dashboard";
        if (courseId != null) {
            Course course = courses.findById(courseId).orElse(null);
            if (course != null) {
                if (instructor && course.getInstructor().getId().equals(user.getId())) next = "/instructor/courses/" + courseId;
                else {
                    if (!enrollments.hasActiveAccess(user.getId(), courseId)) granter.grant(user, course, EnrollmentSource.GRANT, BigDecimal.ZERO, null, null);
                    next = "/learn/" + courseId;
                }
                @SuppressWarnings("unchecked") Map<String, Object> agsClaim = c.get(AGS, Map.class);
                @SuppressWarnings("unchecked") Map<String, Object> link = c.get(C + "resource_link", Map.class);
                @SuppressWarnings("unchecked") Map<String, Object> ctx = c.get(C + "context", Map.class);
                jdbc.update("INSERT INTO lti_links (platform_id, user_id, course_id, sub, context_id, resource_link_id, lineitem_url) VALUES (?, ?, ?, ?, ?, ?, ?) "
                                + "ON DUPLICATE KEY UPDATE course_id = VALUES(course_id), sub = VALUES(sub), context_id = VALUES(context_id), lineitem_url = VALUES(lineitem_url), updated_at = NOW(6)",
                        pending.platformId(), user.getId(), courseId, c.getSubject(), ctx == null ? null : String.valueOf(ctx.get("id")),
                        link == null ? "course-" + courseId : String.valueOf(link.get("id")), agsClaim == null ? null : (String) agsClaim.get("lineitem"));
            }
        }
        AuthResponse t = auth.issueFor(user, "LTI", ip, ua);
        return new LaunchResult(front + "/lti-landing#access=" + enc(t.accessToken()) + "&refresh=" + enc(t.refreshToken()) + "&next=" + enc(next), null, null);
    }

    private Long courseId(Claims c) {
        @SuppressWarnings("unchecked") Map<String, Object> custom = c.get(C + "custom", Map.class);
        Object v = custom == null ? null : (custom.get("course_id") != null ? custom.get("course_id") : custom.get("zivara_course_id"));
        if (v != null) try { return Long.parseLong(String.valueOf(v).trim()); } catch (NumberFormatException ignored) { }
        String target = c.get(C + "target_link_uri", String.class);
        if (target != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&]course=(\\d+)").matcher(target);
            if (m.find()) return Long.parseLong(m.group(1));
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> roles(Claims c) {
        Object r = c.get(C + "roles");
        return r instanceof Collection<?> col ? col.stream().map(String::valueOf).toList() : List.of();
    }

    private User findOrCreate(Claims c, long platformId, boolean instructor) {
        String email = c.get("email", String.class);
        if (email == null || email.isBlank()) email = "lti-" + platformId + "-" + c.getSubject().replaceAll("[^A-Za-z0-9._-]", "") + "@lti.zivara.local";
        email = email.trim().toLowerCase();
        User u = users.findByEmail(email).orElse(null);
        if (u != null) return u;
        String name = c.get("name", String.class);
        if (name == null || name.isBlank()) name = ((c.get("given_name", String.class) == null ? "" : c.get("given_name", String.class)) + " "
                + (c.get("family_name", String.class) == null ? "" : c.get("family_name", String.class))).trim();
        if (name.isBlank()) name = "LMS learner";
        Long role = roles.findByName(instructor ? "INSTRUCTOR" : "STUDENT").orElseThrow().getId();
        userService.create(new AccountDtos.AdminCreateUserRequest(name.length() > 100 ? name.substring(0, 100) : name, email, null, Set.of(role), false));
        return users.findByEmail(email).orElseThrow();
    }

    // ------------------------------------------------------------------ 3. deep linking
    public List<DeepLinkCourse> deepLinkCourses(String session) {
        deepLink(session);
        return courses.findAll().stream().filter(x -> x.getStatus() == CourseStatus.PUBLISHED)
                .sorted((a, b) -> a.getTitle().compareToIgnoreCase(b.getTitle()))
                .map(x -> new DeepLinkCourse(x.getId(), x.getTitle(), null, x.getClassLevel())).toList();
    }

    /** Builds the signed LtiDeepLinkingResponse the browser posts back to the LMS. */
    public Map<String, String> deepLinkRespond(String session, List<Long> courseIds, String apiBase) {
        DeepLink d = deepLink(session);
        deepLinks.remove(session);
        Map<String, Object> pf = jdbc.queryForMap("SELECT * FROM lti_platforms WHERE id = ?", d.platformId());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Long id : courseIds) {
            Course course = courses.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Course " + id + " not found"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", "ltiResourceLink");
            item.put("title", course.getTitle());
            item.put("url", apiBase + "/lti/launch?course=" + id);
            item.put("custom", Map.of("course_id", String.valueOf(id)));
            item.put("lineItem", Map.of("scoreMaximum", 100, "label", course.getTitle()));
            items.add(item);
        }
        LtiKeys.Signing s = keys.signing();
        Date now = new Date();
        var b = Jwts.builder().header().keyId(s.kid()).add("typ", "JWT").and()
                .issuer((String) pf.get("client_id")).audience().add(trim((String) pf.get("issuer"))).and()
                .issuedAt(now).expiration(new Date(now.getTime() + 300_000)).id(UUID.randomUUID().toString())
                .claim("nonce", random())
                .claim(C + "message_type", "LtiDeepLinkingResponse").claim(C + "version", "1.3.0").claim(C + "deployment_id", d.deploymentId())
                .claim(DL + "content_items", items);
        if (d.data() != null) b.claim(DL + "data", d.data());
        return Map.of("returnUrl", d.returnUrl(), "jwt", b.signWith(s.key(), Jwts.SIG.RS256).compact());
    }

    private DeepLink deepLink(String session) {
        DeepLink d = session == null ? null : deepLinks.get(session);
        if (d == null || System.currentTimeMillis() - d.at() > 1_800_000 || !d.tenant().equals(TenantContext.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This course picker has expired; open it again from your LMS");
        }
        return d;
    }

    // ------------------------------------------------------------------ 4. grades back to the LMS (AGS)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEvent(DomainEvent e) {
        Long userId = null, courseId = null;
        Double score = null;
        String progress = "InProgress";
        if (e.document() instanceof WebhookDocuments.LessonProgressDocument d) {
            userId = d.userId(); courseId = d.courseId(); score = (double) d.courseProgressPercent();
            if (d.courseProgressPercent() >= 100) progress = "Completed";
        } else if (e.document() instanceof WebhookDocuments.AttemptDocument d && "EXAM".equals(d.assessmentType())) {
            userId = d.userId(); courseId = d.courseId(); score = (double) d.percent(); progress = "Completed";
        }
        if (userId == null || courseId == null) return;
        List<Map<String, Object>> links = jdbc.queryForList("SELECT l.*, p.client_id, p.auth_token_url FROM lti_links l JOIN lti_platforms p ON p.id = l.platform_id "
                + "WHERE l.user_id = ? AND l.course_id = ? AND l.lineitem_url IS NOT NULL AND p.auth_token_url IS NOT NULL AND p.active = 1", userId, courseId);
        for (Map<String, Object> link : links) {
            Double s = score; String pr = progress;
            executor.execute(() -> sendScore(link, s, pr));
        }
    }

    private void sendScore(Map<String, Object> link, double score, String activityProgress) {
        long linkId = ((Number) link.get("id")).longValue();
        try {
            String token = agsToken(((Number) link.get("platform_id")).longValue(), (String) link.get("client_id"), (String) link.get("auth_token_url"));
            String lineitem = (String) link.get("lineitem_url");
            URI u = URI.create(lineitem);
            String scores = u.getScheme() + "://" + u.getRawAuthority() + u.getRawPath().replaceAll("/+$", "") + "/scores" + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("userId", link.get("sub"));
            body.put("scoreGiven", Math.round(score * 100) / 100.0);
            body.put("scoreMaximum", 100);
            body.put("activityProgress", activityProgress);
            body.put("gradingProgress", "FullyGraded");
            body.put("timestamp", Instant.now().toString());
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(scores)).timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/vnd.ims.lis.v1.score+json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + r.statusCode() + " " + r.body());
            jdbc.update("UPDATE lti_links SET last_score = ?, last_sent_at = NOW(6), last_error = NULL WHERE id = ?", score, linkId);
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage());
            jdbc.update("UPDATE lti_links SET last_error = ? WHERE id = ?", msg.substring(0, Math.min(500, msg.length())), linkId);
            log.warn("LTI grade return failed for link {}: {}", linkId, msg);
        }
    }

    private String agsToken(long platformId, String clientId, String tokenUrl) throws Exception {
        Token t = agsTokens.get(platformId);
        if (t != null && t.expiresAt() > System.currentTimeMillis() + 30_000) return t.value();
        LtiKeys.Signing s = keys.signing();
        Date now = new Date();
        String assertion = Jwts.builder().header().keyId(s.kid()).add("typ", "JWT").and()
                .issuer(clientId).subject(clientId).audience().add(tokenUrl).and().issuedAt(now).expiration(new Date(now.getTime() + 300_000))
                .id(UUID.randomUUID().toString()).signWith(s.key(), Jwts.SIG.RS256).compact();
        String form = "grant_type=client_credentials&client_assertion_type=" + enc("urn:ietf:params:oauth:client-assertion-type:jwt-bearer")
                + "&client_assertion=" + enc(assertion) + "&scope=" + enc("https://purl.imsglobal.org/spec/lti-ags/scope/score");
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(tokenUrl)).timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("Token endpoint answered " + r.statusCode() + ": " + r.body());
        var node = json.readTree(r.body());
        String value = node.path("access_token").asString();
        agsTokens.put(platformId, new Token(value, System.currentTimeMillis() + node.path("expires_in").asLong(3600) * 1000));
        return value;
    }

    public List<Map<String, Object>> links() {
        return jdbc.queryForList("SELECT l.id, p.name platform, u.full_name userName, u.email, c.title course, l.last_score lastScore, l.last_sent_at lastSentAt, l.last_error lastError "
                + "FROM lti_links l JOIN lti_platforms p ON p.id = l.platform_id JOIN users u ON u.id = l.user_id LEFT JOIN courses c ON c.id = l.course_id ORDER BY l.updated_at DESC LIMIT 200");
    }

    // ------------------------------------------------------------------ helpers
    private void cleanup() {
        long cutoff = System.currentTimeMillis() - 600_000;
        logins.values().removeIf(p -> p.at() < cutoff);
        deepLinks.values().removeIf(d -> d.at() < System.currentTimeMillis() - 1_800_000);
    }

    static String random() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }

    static String query(Map<String, String> q) {
        StringBuilder sb = new StringBuilder();
        q.forEach((k, v) -> { if (sb.length() > 0) sb.append('&'); sb.append(enc(k)).append('=').append(enc(v)); });
        return sb.toString();
    }

    private static String trim(String s) { return s == null ? null : s.trim().replaceAll("/+$", ""); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
