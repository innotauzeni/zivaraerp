package com.elearning.lti;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.settings.SiteSettingsService;
import com.elearning.tenant.TenantContext;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import io.jsonwebtoken.Jwts;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Zivara as an LTI 1.3 platform: lessons of type LTI launch an external tool (Turnitin, H5P.com, Kahoot, publisher
 * content…) with single sign-on. The tool's OIDC flow comes back to /lti/platform/auth, which answers with a signed id_token.
 */
@Service
public class LtiPlatformService {
    private static final String C = LtiToolService.C;
    private final JdbcTemplate jdbc;
    private final LtiKeys keys;
    private final LessonRepository lessons;
    private final CourseService courses;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final SiteSettingsService settings;
    private final byte[] key;

    public LtiPlatformService(JdbcTemplate jdbc, LtiKeys keys, LessonRepository lessons, CourseService courses, EnrollmentRepository enrollments,
                              UserRepository users, SiteSettingsService settings, @Value("${app.jwt.secret}") String secret) {
        this.jdbc = jdbc;
        this.keys = keys;
        this.lessons = lessons;
        this.courses = courses;
        this.enrollments = enrollments;
        this.users = users;
        this.settings = settings;
        this.key = ("lti-hint:" + secret).getBytes(StandardCharsets.UTF_8);
    }

    public record Tool(Long id, String name, String clientId, String deploymentId, String loginUrl, String launchUrl, String redirectUris, String jwksUrl,
                       String customParams, boolean sendEmail, boolean active) {
    }

    public record ToolRequest(@NotBlank @Size(max = 120) String name, @NotBlank @Pattern(regexp = "^https?://.+") String loginUrl,
                              @NotBlank @Pattern(regexp = "^https?://.+") String launchUrl, @Size(max = 1500) String redirectUris,
                              @Pattern(regexp = "^$|^https?://.+") String jwksUrl, @Size(max = 1000) String customParams, Boolean sendEmail, Boolean active) {
    }

    /** A form the browser posts to the tool's login URL (OIDC third-party initiated login). */
    public record LaunchForm(String action, Map<String, String> fields, String toolName) {
    }

    // ------------------------------------------------------------------ tools (admin)
    public List<Tool> tools() {
        return jdbc.query("SELECT * FROM lti_tools ORDER BY name", (rs, i) -> new Tool(rs.getLong("id"), rs.getString("name"), rs.getString("client_id"),
                rs.getString("deployment_id"), rs.getString("login_url"), rs.getString("launch_url"), rs.getString("redirect_uris"), rs.getString("jwks_url"),
                rs.getString("custom_params"), rs.getBoolean("send_email"), rs.getBoolean("active")));
    }

    @Transactional
    public Tool save(Long id, ToolRequest r) {
        String redirects = r.redirectUris() == null || r.redirectUris().isBlank() ? r.launchUrl().trim() : r.redirectUris().trim();
        if (id == null) {
            jdbc.update("INSERT INTO lti_tools (name, client_id, deployment_id, login_url, launch_url, redirect_uris, jwks_url, custom_params, send_email, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    r.name().trim(), "zivara-" + UUID.randomUUID().toString().substring(0, 13), "dep-" + UUID.randomUUID().toString().substring(0, 8),
                    r.loginUrl().trim(), r.launchUrl().trim(), redirects, blank(r.jwksUrl()), blank(r.customParams()), r.sendEmail() == null || r.sendEmail(), r.active() == null || r.active());
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            jdbc.update("UPDATE lti_tools SET name = ?, login_url = ?, launch_url = ?, redirect_uris = ?, jwks_url = ?, custom_params = ?, send_email = ?, active = ? WHERE id = ?",
                    r.name().trim(), r.loginUrl().trim(), r.launchUrl().trim(), redirects, blank(r.jwksUrl()), blank(r.customParams()), r.sendEmail() == null || r.sendEmail(),
                    r.active() == null || r.active(), id);
        }
        Long fid = id;
        return tools().stream().filter(t -> t.id().equals(fid)).findFirst().orElseThrow();
    }

    @Transactional
    public void delete(Long id) {
        Integer used = jdbc.queryForObject("SELECT COUNT(*) FROM lessons WHERE type = 'LTI' AND content = ?", Integer.class, String.valueOf(id));
        if (used != null && used > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, used + (used == 1 ? " lesson uses" : " lessons use") + " this tool. Switch it off instead, or change those lessons first.");
        jdbc.update("DELETE FROM lti_tools WHERE id = ?", id);
    }

    // ------------------------------------------------------------------ launch from a lesson
    @Transactional(readOnly = true)
    public LaunchForm launchForm(Long lessonId, String email, String apiBase) {
        Lesson lesson = lessons.findById(lessonId).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
        if (lesson.getType() != LessonType.LTI) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This lesson is not an LTI tool");
        User me = users.findByEmail(email).orElseThrow();
        Long courseId = lesson.getSection().getCourse().getId();
        boolean manager = courses.canManage(lesson.getSection().getCourse(), email);
        if (!manager && !lesson.isPreview() && !enrollments.hasActiveAccess(me.getId(), courseId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course first");
        Tool t = tool(toolIdOf(lesson));
        if (!t.active()) throw new ResponseStatusException(HttpStatus.CONFLICT, "This tool is switched off");
        long exp = Instant.now().getEpochSecond() + 300;
        String payload = me.getId() + "." + lessonId + "." + t.id() + "." + (manager ? 1 : 0) + "." + exp + "." + TenantContext.code();
        String hint = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + sign(payload);
        Map<String, String> f = new LinkedHashMap<>();
        f.put("iss", apiBase);
        f.put("login_hint", String.valueOf(me.getId()));
        f.put("target_link_uri", t.launchUrl());
        f.put("lti_message_hint", hint);
        f.put("client_id", t.clientId());
        f.put("lti_deployment_id", t.deploymentId());
        return new LaunchForm(t.loginUrl(), f, t.name());
    }

    /** The tool's authentication request: answer with a signed id_token posted to the tool. */
    @Transactional(readOnly = true)
    public Map<String, String> authResponse(Map<String, String> p, String apiBase) {
        String[] parts = verifyHint(p.get("lti_message_hint"));
        long userId = Long.parseLong(parts[0]), lessonId = Long.parseLong(parts[1]), toolId = Long.parseLong(parts[2]);
        boolean manager = "1".equals(parts[3]);
        Tool t = tool(toolId);
        if (!t.clientId().equals(p.get("client_id"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown client_id");
        if (!String.valueOf(userId).equals(p.get("login_hint"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "login_hint mismatch");
        String redirect = p.get("redirect_uri");
        List<String> allowed = Arrays.stream(t.redirectUris().split("[,\\s]+")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (redirect == null || !allowed.contains(redirect)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "redirect_uri is not registered for this tool");
        if (!"id_token".equals(p.get("response_type"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "response_type must be id_token");
        User u = users.findById(userId).orElseThrow();
        Lesson lesson = lessons.findById(lessonId).orElseThrow();
        var course = lesson.getSection().getCourse();
        Map<String, String> custom = new LinkedHashMap<>();
        if (t.customParams() != null) for (String line : t.customParams().split("\\r?\\n|;")) {
            int eq = line.indexOf('=');
            if (eq > 0) custom.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        String[] names = u.getFullName().trim().split("\\s+", 2);
        LtiKeys.Signing s = keys.signing();
        Date now = new Date();
        var b = Jwts.builder().header().keyId(s.kid()).add("typ", "JWT").and()
                .issuer(apiBase).subject(String.valueOf(u.getId())).audience().add(t.clientId()).and()
                .issuedAt(now).expiration(new Date(now.getTime() + 300_000)).id(UUID.randomUUID().toString())
                .claim("nonce", p.get("nonce")).claim("azp", t.clientId())
                .claim(C + "message_type", "LtiResourceLinkRequest").claim(C + "version", "1.3.0").claim(C + "deployment_id", t.deploymentId())
                .claim(C + "target_link_uri", t.launchUrl())
                .claim(C + "resource_link", Map.of("id", "zivara-lesson-" + lessonId, "title", lesson.getTitle()))
                .claim(C + "roles", List.of(manager ? "http://purl.imsglobal.org/vocab/lis/v2/membership#Instructor" : "http://purl.imsglobal.org/vocab/lis/v2/membership#Learner"))
                .claim(C + "context", Map.of("id", "zivara-course-" + course.getId(), "label", course.getSlug(), "title", course.getTitle(),
                        "type", List.of("http://purl.imsglobal.org/vocab/lis/v2/course#CourseOffering")))
                .claim(C + "tool_platform", Map.of("guid", TenantContext.code() + "@" + apiBase, "name", settings.get().siteName(), "product_family_code", "zivara", "version", "1"))
                .claim(C + "launch_presentation", Map.of("document_target", "iframe", "locale", "en"))
                .claim("name", u.getFullName()).claim("given_name", names[0]).claim("family_name", names.length > 1 ? names[1] : "");
        if (t.sendEmail()) b.claim("email", u.getEmail());
        if (!custom.isEmpty()) b.claim(C + "custom", custom);
        Map<String, String> out = new LinkedHashMap<>();
        out.put("action", redirect);
        out.put("id_token", b.signWith(s.key(), Jwts.SIG.RS256).compact());
        if (p.get("state") != null) out.put("state", p.get("state"));
        return out;
    }

    private static long toolIdOf(Lesson lesson) {
        String c = lesson.getContent() == null ? "" : lesson.getContent().trim();
        try { return Long.parseLong(c.contains("|") ? c.substring(0, c.indexOf('|')) : c); }
        catch (NumberFormatException e) { throw new ResponseStatusException(HttpStatus.CONFLICT, "This lesson has no LTI tool chosen"); }
    }

    private Tool tool(long id) {
        return tools().stream().filter(t -> t.id() == id).findFirst().orElseThrow(() -> new ResourceNotFoundException("LTI tool not found"));
    }

    private String[] verifyHint(String hint) {
        try {
            int dot = hint.lastIndexOf('.');
            String payload = new String(Base64.getUrlDecoder().decode(hint.substring(0, dot)), StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8), hint.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) throw new IllegalArgumentException();
            String[] p = payload.split("\\.");
            if (Long.parseLong(p[4]) < Instant.now().getEpochSecond() || !p[5].equals(TenantContext.code())) throw new IllegalArgumentException();
            return p;
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The launch has expired; open the lesson again");
        }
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

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
