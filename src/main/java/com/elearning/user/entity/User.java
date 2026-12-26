package com.elearning.user.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.rbac.entity.Role;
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
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = "uk_users_email", columnNames = "email")})
public class User extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(nullable = false, name = "password_hash", length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status = AccountStatus.ACTIVE;

    /** Short tagline, e.g. "Senior Java developer" (shown on instructor profiles). */
    @Column(length = 120)
    private String headline;

    @Column(length = 2000)
    private String bio;

    @Column(length = 30)
    private String phone;

    /** Storage key of the profile photo. */
    @Column(name = "avatar_key", length = 255)
    private String avatarKey;

    /** Receive notification emails (announcements, answers, receipts…). */
    @Column(name = "email_notifications", nullable = false)
    private boolean emailNotifications = true;

    @Column(name = "last_login_at")
    private java.time.LocalDateTime lastLoginAt;

    @ManyToMany
    @JoinTable(name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    /** Learner's stage (ECD … TERTIARY); young learners get the Kids zone first. */
    @jakarta.persistence.Column(name = "education_level", length = 30)
    private String educationLevel;

    public boolean hasRole(String roleName) {
        return roles.stream().anyMatch(r -> r.getName().equals(roleName));
    }
}
