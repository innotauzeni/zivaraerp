package com.elearning.tenant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The schools on this installation, read from the platform database's tenants table and kept in memory.
 * A request finds its school by web address: one of the school's own domains, or "{code}.{base domain}"
 * (for example demo.localhost or demo.zivara.co.zw).
 */
@Component
public class TenantRegistry {
    private static final Logger log = LoggerFactory.getLogger(TenantRegistry.class);

    private final JdbcTemplate jdbc;
    private final String mainDb;
    private final Tenant defaultTenant;
    private final Set<String> baseDomains;
    private volatile Map<String, Tenant> byCode = Map.of();
    private volatile Map<String, Tenant> byDomain = Map.of();

    public TenantRegistry(javax.sql.DataSource dataSource,
                          @Value("${app.tenancy.default-code:main}") String defaultCode,
                          @Value("${app.tenancy.base-domains:localhost}") String baseDomains) {
        this.jdbc = new JdbcTemplate(dataSource);   // own template: the shared one waits for Flyway, which needs this registry
        this.mainDb = this.jdbc.queryForObject("SELECT DATABASE()", String.class);
        this.defaultTenant = new Tenant(0L, defaultCode, "Platform", mainDb, List.of(), null, Tenant.Status.ACTIVE, null, null, true);
        this.baseDomains = Arrays.stream(baseDomains.split(",")).map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
        TenantContext.setDefault(defaultTenant);
    }

    public String mainDb() {
        return mainDb;
    }

    public Tenant defaultTenant() {
        return defaultTenant;
    }

    public Set<String> baseDomains() {
        return baseDomains;
    }

    /** Reloads the list (called every minute and after every change). Quietly keeps the old list before V17 exists. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void refresh() {
        try {
            List<Tenant> rows = jdbc.query("SELECT id, code, name, db_name, domains, public_url, status, max_users, max_courses FROM `"
                    + mainDb + "`.tenants", (rs, i) -> new Tenant(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                    rs.getString("db_name"), splitDomains(rs.getString("domains")), rs.getString("public_url"),
                    Tenant.Status.valueOf(rs.getString("status")), (Integer) rs.getObject("max_users"), (Integer) rs.getObject("max_courses"), false));
            Map<String, Tenant> codes = new HashMap<>(), domains = new HashMap<>();
            for (Tenant t : rows) {
                codes.put(t.code(), t);
                for (String d : t.domains()) domains.put(d, t);
            }
            byCode = Map.copyOf(codes);
            byDomain = Map.copyOf(domains);
        } catch (RuntimeException e) {
            log.debug("Tenants not loaded yet: {}", e.getMessage());
        }
    }

    public static List<String> splitDomains(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Arrays.stream(s.split("[,\\s]+")).map(d -> d.trim().toLowerCase(Locale.ROOT)).filter(d -> !d.isEmpty()).distinct().toList();
    }

    public Tenant byCode(String code) {
        if (code == null) return null;
        String c = code.trim().toLowerCase(Locale.ROOT);
        return c.equals(defaultTenant.code()) ? defaultTenant : byCode.get(c);
    }

    /** All schools that are not the platform, whatever their status. */
    public List<Tenant> schools() {
        return new ArrayList<>(byCode.values());
    }

    /** The platform plus every active school: used by background jobs. */
    public List<Tenant> allActive() {
        List<Tenant> list = new ArrayList<>();
        list.add(defaultTenant);
        byCode.values().stream().filter(Tenant::active).forEach(list::add);
        return list;
    }

    /** Runs the action once per active tenant, each in its own tenant context; one failing school does not stop the rest. */
    public void forEachActive(Runnable action) {
        for (Tenant t : allActive()) {
            TenantContext.run(t, () -> {
                try {
                    action.run();
                } catch (RuntimeException e) {
                    log.warn("Background job failed for tenant {}: {}", t.code(), e.getMessage());
                }
            });
        }
    }

    /** Result of looking up a host: the tenant, or null when the address is a school sub-domain that does not exist. */
    public Tenant resolveHost(String host) {
        if (host == null || host.isBlank()) return defaultTenant;
        String h = host.trim().toLowerCase(Locale.ROOT);
        int comma = h.indexOf(',');
        if (comma > 0) h = h.substring(0, comma).trim();         // X-Forwarded-Host may hold a list
        if (h.startsWith("[")) return defaultTenant;              // IPv6 literal
        int colon = h.lastIndexOf(':');
        if (colon > 0) h = h.substring(0, colon);
        Tenant t = byDomain.get(h);
        if (t != null) return t;
        int dot = h.indexOf('.');
        if (dot > 0) {
            String label = h.substring(0, dot), rest = h.substring(dot + 1);
            if (baseDomains.contains(rest)) {
                if (label.equals("www") || label.equals(defaultTenant.code())) return defaultTenant;
                return byCode.get(label);
            }
        }
        return defaultTenant;
    }
}
