package com.elearning.tenant;

import java.util.List;

/** A school or company running on this installation, with its own database. The default tenant is the platform itself. */
public record Tenant(Long id, String code, String name, String dbName, List<String> domains, String publicUrl,
                     Status status, Integer maxUsers, Integer maxCourses, boolean isDefault) {
    public enum Status { PROVISIONING, ACTIVE, SUSPENDED, FAILED }

    public boolean active() {
        return status == Status.ACTIVE;
    }
}
