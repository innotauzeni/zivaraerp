package com.elearning.tenant;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.rbac.repository.RoleRepository;
import com.elearning.user.dto.AccountDtos;
import com.elearning.user.service.UserService;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Creates, changes, suspends and removes schools. Only usable from the platform (default) tenant. */
@Service
public class PlatformService {
    private static final Logger log = LoggerFactory.getLogger(PlatformService.class);
    private static final Set<String> RESERVED = Set.of("main", "www", "api", "admin", "app", "t", "files", "platform", "mail", "static", "cdn");

    private final JdbcTemplate jdbc;
    private final TenantRegistry registry;
    private final TenantMigrations migrations;
    private final UserService users;
    private final RoleRepository roles;
    private final String platformUrl;

    public PlatformService(JdbcTemplate jdbc, TenantRegistry registry, TenantMigrations migrations, UserService users, RoleRepository roles,
                           @org.springframework.beans.factory.annotation.Value("${app.public-url:http://localhost:4300}") String platformUrl) {
        this.platformUrl = platformUrl;
        this.jdbc = jdbc;
        this.registry = registry;
        this.migrations = migrations;
        this.users = users;
        this.roles = roles;
    }

    public record CreateRequest(
            @NotBlank @Pattern(regexp = "^[a-z][a-z0-9-]{1,29}$", message = "Code: 2–30 lowercase letters, digits or dashes, starting with a letter") String code,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String domains,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Web address must start with http:// or https://") String publicUrl,
            @PositiveOrZero Integer maxUsers,
            @PositiveOrZero Integer maxCourses,
            @NotBlank @Size(max = 100) String adminName,
            @NotBlank @Email @Size(max = 150) String adminEmail,
            @Size(min = 8, max = 72) String adminPassword,
            @Size(max = 1000) String notes) {
    }

    public record UpdateRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String domains,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Web address must start with http:// or https://") String publicUrl,
            @PositiveOrZero Integer maxUsers,
            @PositiveOrZero Integer maxCourses,
            @Size(max = 150) String contactName,
            @Size(max = 150) String contactEmail,
            @Size(max = 1000) String notes) {
    }

    public record SchoolView(Long id, String code, String name, String dbName, List<String> domains, String publicUrl, String address,
                             String status, Integer maxUsers, Integer maxCourses, String contactName, String contactEmail, String notes,
                             String lastError, LocalDateTime createdAt, Map<String, Long> stats, String storage) {
    }

    public record Created(SchoolView school, String adminEmail, String temporaryPassword) {
    }

    public record Overview(String platformCode, List<String> baseDomains, List<SchoolView> schools) {
    }

    private void requirePlatform() {
        if (!TenantContext.isDefault()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private String t(String table) {
        return "`" + registry.mainDb() + "`." + table;
    }

    public Overview list() {
        requirePlatform();
        List<SchoolView> list = jdbc.query("SELECT * FROM " + t("tenants") + " ORDER BY name", (rs, i) -> view(rs));
        return new Overview(registry.defaultTenant().code(), List.copyOf(registry.baseDomains()), list);
    }

    public SchoolView get(Long id) {
        requirePlatform();
        return jdbc.query("SELECT * FROM " + t("tenants") + " WHERE id = ?", (rs, i) -> view(rs), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found"));
    }

    private SchoolView view(java.sql.ResultSet rs) throws java.sql.SQLException {
        String code = rs.getString("code"), db = rs.getString("db_name"), status = rs.getString("status");
        Map<String, Long> stats = new LinkedHashMap<>();
        String storage = null;
        if ("ACTIVE".equals(status) || "SUSPENDED".equals(status)) {
            for (String table : List.of("users", "courses", "enrollments")) {
                try { stats.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM `" + db + "`." + table, Long.class)); }
                catch (RuntimeException e) { stats.put(table, null); }
            }
            try {
                storage = jdbc.queryForObject("SELECT CASE WHEN provider = 'S3' THEN CONCAT(COALESCE(preset, 's3'), ' · ', bucket) ELSE 'Platform storage' END FROM `"
                        + db + "`.storage_settings WHERE id = 1", String.class);
            } catch (RuntimeException ignored) {
            }
        }
        List<String> domains = TenantRegistry.splitDomains(rs.getString("domains"));
        return new SchoolView(rs.getLong("id"), code, rs.getString("name"), db, domains, rs.getString("public_url"),
                address(code, domains, rs.getString("public_url")), status, (Integer) rs.getObject("max_users"), (Integer) rs.getObject("max_courses"),
                rs.getString("contact_name"), rs.getString("contact_email"), rs.getString("notes"), rs.getString("last_error"),
                rs.getTimestamp("created_at").toLocalDateTime(), stats, storage);
    }

    /** Where people open the school: its public URL, else its first domain, else "{code}.{first base domain}". */
    private String address(String code, List<String> domains, String publicUrl) {
        Tenant t = new Tenant(-1L, code, code, null, domains, publicUrl, Tenant.Status.ACTIVE, null, null, false);
        return TenantContext.call(t, () -> TenantUrls.defaultPublicUrl(platformUrl));
    }

    public Created create(CreateRequest r) {
        requirePlatform();
        String code = r.code().trim().toLowerCase(Locale.ROOT);
        if (RESERVED.contains(code)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"" + code + "\" is reserved; choose another code");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM " + t("tenants") + " WHERE code = ?", Integer.class, code);
        if (exists != null && exists > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "A school with this code already exists");
        String domains = checkDomains(r.domains(), null);
        String db = (registry.mainDb() + "_t_" + code.replace('-', '_'));
        if (db.length() > 64) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Code is too long");
        Integer dbExists = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = ?", Integer.class, db);
        if (dbExists != null && dbExists > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "A database named " + db + " already exists on the server");

        jdbc.update("INSERT INTO " + t("tenants") + " (code, name, db_name, domains, public_url, status, max_users, max_courses, contact_name, contact_email, notes) "
                        + "VALUES (?, ?, ?, ?, ?, 'PROVISIONING', ?, ?, ?, ?, ?)",
                code, r.name().trim(), db, domains, blank(r.publicUrl()), r.maxUsers(), r.maxCourses(), r.adminName().trim(),
                r.adminEmail().trim().toLowerCase(Locale.ROOT), blank(r.notes()));
        Long id = jdbc.queryForObject("SELECT id FROM " + t("tenants") + " WHERE code = ?", Long.class, code);
        String password = provision(id, code, r.name().trim(), db, r.publicUrl(), r.adminName(), r.adminEmail(), r.adminPassword());
        return new Created(get(id), r.adminEmail().trim().toLowerCase(Locale.ROOT), password);
    }

    /** Creates the database, its tables and the school's first administrator. On failure the school is marked FAILED with the reason. */
    private String provision(Long id, String code, String name, String db, String publicUrl, String adminName, String adminEmail, String adminPassword) {
        try {
            Map<String, Object> cs = jdbc.queryForMap("SELECT DEFAULT_CHARACTER_SET_NAME cs, DEFAULT_COLLATION_NAME co FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = ?", registry.mainDb());
            jdbc.execute("CREATE DATABASE IF NOT EXISTS `" + db + "` CHARACTER SET " + cs.get("cs") + " COLLATE " + cs.get("co"));
            migrations.migrate(db);
            jdbc.update("UPDATE `" + db + "`.site_settings SET site_name = ?, public_url = ? WHERE id = 1", name.length() > 100 ? name.substring(0, 100) : name, blank(publicUrl));
            Tenant tenant = new Tenant(id, code, name, db, List.of(), blank(publicUrl), Tenant.Status.ACTIVE, null, null, false);
            AccountDtos.CreatedUserResponse admin = TenantContext.call(tenant, () -> {
                Long adminRole = roles.findByName("ADMIN").orElseThrow().getId();
                return users.create(new AccountDtos.AdminCreateUserRequest(adminName.trim(), adminEmail.trim(),
                        adminPassword == null || adminPassword.isBlank() ? null : adminPassword, Set.of(adminRole), false));
            });
            jdbc.update("UPDATE " + t("tenants") + " SET status = 'ACTIVE', last_error = NULL, updated_at = NOW(6) WHERE id = ?", id);
            registry.refresh();
            log.info("School {} created with database {}", code, db);
            return admin.temporaryPassword();
        } catch (RuntimeException e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.error("Could not set up school {}: {}", code, msg, e);
            jdbc.update("UPDATE " + t("tenants") + " SET status = 'FAILED', last_error = ?, updated_at = NOW(6) WHERE id = ?",
                    msg.length() > 1000 ? msg.substring(0, 1000) : msg, id);
            registry.refresh();
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not set up the school: " + msg);
        }
    }

    public SchoolView update(Long id, UpdateRequest r) {
        requirePlatform();
        get(id);
        String domains = checkDomains(r.domains(), id);
        jdbc.update("UPDATE " + t("tenants") + " SET name = ?, domains = ?, public_url = ?, max_users = ?, max_courses = ?, contact_name = ?, contact_email = ?, notes = ?, updated_at = NOW(6) WHERE id = ?",
                r.name().trim(), domains, blank(r.publicUrl()), r.maxUsers(), r.maxCourses(), blank(r.contactName()), blank(r.contactEmail()), blank(r.notes()), id);
        registry.refresh();
        return get(id);
    }

    public SchoolView setStatus(Long id, boolean active) {
        requirePlatform();
        SchoolView s = get(id);
        if (active && !(s.status().equals("SUSPENDED") || s.status().equals("ACTIVE"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a suspended school can be re-activated");
        }
        if (!active && !s.status().equals("ACTIVE")) throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an active school can be suspended");
        jdbc.update("UPDATE " + t("tenants") + " SET status = ?, updated_at = NOW(6) WHERE id = ?", active ? "ACTIVE" : "SUSPENDED", id);
        registry.refresh();
        return get(id);
    }

    /** Removes a suspended or failed school and its database. Files in storage are left in place. */
    public void delete(Long id, String confirmCode) {
        requirePlatform();
        SchoolView s = get(id);
        if (s.status().equals("ACTIVE") || s.status().equals("PROVISIONING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Suspend the school before deleting it");
        }
        if (confirmCode == null || !confirmCode.trim().equals(s.code())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type the school's code to confirm");
        }
        if (!s.dbName().startsWith(registry.mainDb() + "_t_")) throw new IllegalStateException("Refusing to drop " + s.dbName());
        jdbc.execute("DROP DATABASE IF EXISTS `" + s.dbName() + "`");
        jdbc.update("DELETE FROM " + t("tenants") + " WHERE id = ?", id);
        registry.refresh();
        log.warn("School {} deleted (database {} dropped)", s.code(), s.dbName());
    }

    private String checkDomains(String raw, Long selfId) {
        List<String> list = new ArrayList<>(TenantRegistry.splitDomains(raw));
        for (String d : list) {
            if (!d.matches("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"" + d + "\" is not a valid domain (no http://, no paths)");
            }
            Tenant other = registry.resolveHost(d);
            if (other != null && !other.isDefault() && !other.id().equals(selfId) && other.domains().contains(d)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, d + " is already used by " + other.name());
            }
        }
        return list.isEmpty() ? null : String.join(",", list);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim().replaceAll("/+$", "");
    }
}
