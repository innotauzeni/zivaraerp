package com.elearning.tenant;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.stereotype.Component;

/**
 * Keeps every school's database on the same schema version: the platform database is migrated first,
 * then each school's, at startup and when a school is created.
 */
@Component
public class TenantMigrations implements FlywayMigrationStrategy {
    private static final Logger log = LoggerFactory.getLogger(TenantMigrations.class);
    private final TenantRegistry registry;
    private volatile Configuration base;

    public TenantMigrations(TenantRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void migrate(Flyway flyway) {
        base = flyway.getConfiguration();
        flyway.migrate();
        registry.refresh();
        for (Tenant t : registry.schools()) {
            if (t.status() == Tenant.Status.PROVISIONING || t.status() == Tenant.Status.FAILED) continue;
            try {
                migrate(t.dbName());
            } catch (RuntimeException e) {
                log.error("Could not migrate the database of school {} ({}): {}", t.code(), t.dbName(), e.getMessage());
            }
        }
    }

    /** Brings one school database up to date (creates the tables in a new, empty database). */
    public void migrate(String dbName) {
        if (base == null) throw new IllegalStateException("Migrations have not run yet");
        Flyway.configure().configuration(base).schemas(dbName).defaultSchema(dbName).createSchemas(false).load().migrate();
    }
}
