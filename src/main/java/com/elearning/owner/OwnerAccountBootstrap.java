package com.elearning.owner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import com.elearning.rbac.entity.RoleNames;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.tenant.TenantContext;
import com.elearning.tenant.TenantRegistry;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

/**
 * Creates the platform's own system-owner account from OWNER_BOOTSTRAP_EMAIL / OWNER_BOOTSTRAP_PASSWORD (main site only).
 * The owner is a separate person from the administrators and holds only the SYSTEM_OWNER role. Once it exists, the
 * SYSTEM_OWNER role is taken away from every other account, so administrators go back to running the institution only.
 */
@Component
public class OwnerAccountBootstrap {
    private static final Logger log = LoggerFactory.getLogger(OwnerAccountBootstrap.class);
    private final JdbcTemplate jdbc;
    private final TenantRegistry tenants;
    private final PasswordEncoder encoder;
    private final UserRepository users;
    private final RoleRepository roles;
    private final TransactionTemplate tx;
    private final String email;
    private final String password;
    private final String name;

    public OwnerAccountBootstrap(JdbcTemplate jdbc, TenantRegistry tenants, PasswordEncoder encoder, UserRepository users, RoleRepository roles,
                                 TransactionTemplate tx, @Value("${app.owner-bootstrap.email:}") String email,
                                 @Value("${app.owner-bootstrap.password:}") String password,
                                 @Value("${app.owner-bootstrap.full-name:System Owner}") String name) {
        this.jdbc = jdbc;
        this.tenants = tenants;
        this.encoder = encoder;
        this.users = users;
        this.roles = roles;
        this.tx = tx;
        this.email = email == null ? "" : email.trim().toLowerCase();
        this.password = password;
        this.name = name;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(-1)
    public void ensureOwnerAccount() {
        if (email.isBlank()) return;
        TenantContext.run(tenants.defaultTenant(), () -> tx.executeWithoutResult(s -> {
            User owner = users.findByEmail(email).orElse(null);
            if (owner == null) {
                if (password == null || password.length() < 10) {
                    log.warn("OWNER_BOOTSTRAP_PASSWORD must be at least 10 characters; the owner account was not created");
                    return;
                }
                owner = new User();
                owner.setFullName(name);
                owner.setEmail(email);
                owner.setPasswordHash(encoder.encode(password));
                owner.setStatus(AccountStatus.ACTIVE);
                owner.getRoles().add(roles.findByName(RoleNames.SYSTEM_OWNER).orElseThrow());
                owner = users.save(owner);
                log.info("System owner account created: {}", email);
            } else if (!owner.hasRole(RoleNames.SYSTEM_OWNER)) {
                owner.getRoles().add(roles.findByName(RoleNames.SYSTEM_OWNER).orElseThrow());
            }
            users.flush();
            int moved = jdbc.update("DELETE ur FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE r.name = 'SYSTEM_OWNER' AND ur.user_id <> ?", owner.getId());
            if (moved > 0) log.info("SYSTEM_OWNER role removed from {} other account(s); {} is now the only system owner", moved, email);
        }));
    }
}
