package com.elearning.rbac.dto;

import com.elearning.rbac.entity.Permission;
import com.elearning.rbac.entity.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class RbacDtos {
    private RbacDtos() {
    }

    public record RoleRequest(
            @NotBlank
            @Size(max = 50)
            @Pattern(regexp = "[A-Za-z0-9_]+", message = "Use letters, digits and underscores only")
            String name,

            @Pattern(regexp = "platform|client", message = "Level must be 'platform' or 'client'")
            String level,

            @Size(max = 255)
            String description
    ) {
    }

    public record RoleResponse(Long id, String name, String type, String level, String description) {
        public static RoleResponse from(Role r) {
            return new RoleResponse(r.getId(), r.getName(), r.getType(), r.getLevel(), r.getDescription());
        }
    }

    public record RoleDetailResponse(
            Long id, String name, String type, String level, String description,
            List<Long> permissionIds,
            List<Long> menuIds
    ) {
        public static RoleDetailResponse from(Role r) {
            return new RoleDetailResponse(r.getId(), r.getName(), r.getType(), r.getLevel(), r.getDescription(),
                    r.getPermissions().stream().map(Permission::getId).sorted().toList(),
                    r.getMenus().stream().map(m -> m.getId()).sorted().toList());
        }
    }

    public record PermissionResponse(Long id, String name, String displayName, String module, boolean active) {
        public static PermissionResponse from(Permission p) {
            return new PermissionResponse(p.getId(), p.getName(), p.getDisplayName(), p.getModule(), p.isActive());
        }
    }
}
