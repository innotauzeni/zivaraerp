package com.elearning.owner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.elearning.tenant.TenantContext;
import com.elearning.tenant.TenantRegistry;

/**
 * At start-up: the SYSTEM_OWNER role gets every permission and menu that exists (new ones are added by later
 * migrations), and if the platform has no owner yet, its longest-standing active administrator becomes the owner.
 */
@Component
public class OwnerBootstrap {
    private static final Logger log = LoggerFactory.getLogger(OwnerBootstrap.class);
    private final JdbcTemplate jdbc;
    private final TenantRegistry tenants;

    public OwnerBootstrap(JdbcTemplate jdbc, TenantRegistry tenants) {
        this.jdbc = jdbc;
        this.tenants = tenants;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(0)
    public void ensureOwner() {
        tenants.forEachActive(() -> {
            jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT r.id, p.id FROM roles r CROSS JOIN permissions p "
                    + "WHERE r.name = 'SYSTEM_OWNER' AND NOT EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id)");
            jdbc.update("INSERT INTO role_menus (role_id, system_module_id) SELECT r.id, m.id FROM roles r CROSS JOIN system_modules m "
                    + "WHERE r.name = 'SYSTEM_OWNER' AND NOT EXISTS (SELECT 1 FROM role_menus rm WHERE rm.role_id = r.id AND rm.system_module_id = m.id)");
        });
        TenantContext.run(tenants.defaultTenant(), () -> {
            Integer owners = jdbc.queryForObject("SELECT COUNT(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE r.name = 'SYSTEM_OWNER'", Integer.class);
            if (owners != null && owners > 0) return;
            Long first = jdbc.query("SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id "
                    + "WHERE r.name = 'ADMIN' AND u.status = 'ACTIVE' ORDER BY u.created_at, u.id LIMIT 1", rs -> rs.next() ? rs.getLong(1) : null);
            if (first == null) return;
            jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = 'SYSTEM_OWNER'", first);
            log.info("User {} is now the system owner (no owner existed)", first);
        });
    }
}
