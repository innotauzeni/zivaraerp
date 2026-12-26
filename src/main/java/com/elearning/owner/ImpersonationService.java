package com.elearning.owner;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.auth.security.JwtService;
import com.elearning.rbac.entity.RoleNames;
import com.elearning.tenant.PlatformService;
import com.elearning.tenant.Tenant;
import com.elearning.tenant.TenantContext;
import com.elearning.tenant.TenantRegistry;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

/**
 * "Sign in as": a system owner acts as another user (to support them or check what they see) with a one-hour token
 * that cannot change the user's password or sessions. Every use is written to the impersonation log.
 */
@Service
public class ImpersonationService {
    private static final int MINUTES = 60;
    private final UserRepository users;
    private final JwtService jwt;
    private final JdbcTemplate jdbc;
    private final TenantRegistry tenants;
    private final PlatformService platform;

    public ImpersonationService(UserRepository users, JwtService jwt, JdbcTemplate jdbc, TenantRegistry tenants, PlatformService platform) {
        this.users = users;
        this.jwt = jwt;
        this.jdbc = jdbc;
        this.tenants = tenants;
        this.platform = platform;
    }

    public record Started(String accessToken, long expiresInSeconds, Long userId, String fullName, String email, String schoolCode,
                          String schoolAddress) {
    }

    public record LogEntry(Long id, String actorEmail, String actorName, String targetEmail, String targetName, String school,
                           String reason, String ip, LocalDateTime startedAt) {
    }

    /** Act as a user of the current school/platform. */
    public Started start(Long userId, String actorEmail, String reason, String ip) {
        User actor = users.findByEmail(actorEmail).orElseThrow();
        User target = users.findWithAuthoritiesById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        check(actor, target);
        String token = jwt.generateImpersonationToken(target.getEmail(), actor.getEmail(), actor.getFullName(), MINUTES);
        log(actor.getEmail(), actor.getFullName(), target, TenantContext.code(), reason, ip);
        return new Started(token, MINUTES * 60L, target.getId(), target.getFullName(), target.getEmail(), TenantContext.code(), null);
    }

    /** Platform owner acts as a user inside a school (by email, or the school's first administrator). */
    public Started startInSchool(Long schoolId, String email, String actorEmail, String reason, String ip) {
        User actor = users.findByEmail(actorEmail).orElseThrow();
        PlatformService.SchoolView school = platform.get(schoolId);
        Tenant tenant = tenants.byCode(school.code());
        if (tenant == null || !tenant.active()) throw new ResponseStatusException(HttpStatus.CONFLICT, "The school is not active");
        return TenantContext.call(tenant, () -> {
            User target;
            if (email == null || email.isBlank()) {
                Long id = jdbc.query("SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id "
                        + "WHERE r.name = 'ADMIN' AND u.status = 'ACTIVE' ORDER BY u.created_at, u.id LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
                if (id == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The school has no active administrator");
                target = users.findWithAuthoritiesById(id).orElseThrow();
            } else {
                target = users.findWithAuthoritiesByEmail(email.trim().toLowerCase(Locale.ROOT))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No user with that email in " + school.name()));
            }
            if (target.getStatus() != AccountStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.CONFLICT, "That account is disabled");
            String token = jwt.generateImpersonationToken(target.getEmail(), actor.getEmail(), actor.getFullName(), MINUTES);
            Started s = new Started(token, MINUTES * 60L, target.getId(), target.getFullName(), target.getEmail(), school.code(), school.address());
            TenantContext.run(tenants.defaultTenant(), () -> log(actor.getEmail(), actor.getFullName(), target, school.code(), reason, ip));
            return s;
        });
    }

    public List<LogEntry> log(int limit) {
        return jdbc.query("SELECT id, actor_email, actor_name, target_email, target_name, tenant_code, reason, ip, started_at FROM impersonation_log "
                        + "ORDER BY started_at DESC, id DESC LIMIT ?",
                (rs, i) -> new LogEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getTimestamp(9).toLocalDateTime()), Math.min(Math.max(limit, 1), 500));
    }

    private static void check(User actor, User target) {
        if (actor.getId().equals(target.getId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You are already signed in as yourself");
        if (target.hasRole(RoleNames.SYSTEM_OWNER)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot sign in as another system owner");
        if (target.getStatus() != AccountStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.CONFLICT, "That account is disabled");
    }

    private void log(String actorEmail, String actorName, User target, String school, String reason, String ip) {
        jdbc.update("INSERT INTO impersonation_log (actor_email, actor_name, target_user_id, target_email, target_name, tenant_code, reason, ip) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                actorEmail, actorName, TenantContext.isDefault() ? target.getId() : null, target.getEmail(), target.getFullName(), school,
                reason == null || reason.isBlank() ? null : reason.trim().substring(0, Math.min(500, reason.trim().length())), ip);
    }
}
