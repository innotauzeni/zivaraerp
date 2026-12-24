package com.elearning.rbac.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.menu.entity.SystemModule;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "roles", uniqueConstraints = {
        @UniqueConstraint(name = "uk_roles_name", columnNames = "name")})
public class Role extends BaseEntity {
    public static final String TYPE_SYSTEM = "system";
    public static final String TYPE_CUSTOM = "custom";
    public static final String LEVEL_PLATFORM = "platform";
    public static final String LEVEL_CLIENT = "client";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    /** "system" (seeded, cannot be deleted) or "custom". */
    @Column(nullable = false, length = 20)
    private String type = TYPE_CUSTOM;

    /** "platform" roles are for staff (admins); "client" roles are for students and instructors. */
    @Column(nullable = false, length = 20)
    private String level = LEVEL_CLIENT;

    @Column(length = 255)
    private String description;

    @ManyToMany
    @JoinTable(name = "role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<Permission> permissions = new HashSet<>();

    /** Sidebar items (SystemModule) this role can see. */
    @ManyToMany
    @JoinTable(name = "role_menus",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "system_module_id"))
    private Set<SystemModule> menus = new HashSet<>();

    public boolean isSystemRole() {
        return TYPE_SYSTEM.equals(type);
    }
}
