package com.elearning.user.service;

import com.elearning.auth.repository.RefreshTokenRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.rbac.entity.Role;
import com.elearning.rbac.entity.RoleNames;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.user.dto.AccountType;
import com.elearning.user.dto.RegisterRequest;
import com.elearning.user.dto.UserResponse;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccountService accountService;
    private final com.elearning.auth.service.PasswordResetService passwordResets;
    private final com.elearning.tenant.TenantLimits limits;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        limits.checkUsers();
        AccountType type = request.accountType() == null ? AccountType.STUDENT : request.accountType();
        Role role = roleRepository.findByName(type.name())
                .orElseThrow(() -> new IllegalStateException("Seeded role missing: " + type));

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setStatus(AccountStatus.ACTIVE);
        user.getRoles().add(role);
        UserResponse saved = UserResponse.from(userRepository.save(user));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.UserRegistered, saved.id(), null, saved);
        passwordResets.sendRegistrationWelcome(user);
        return saved;
    }

    /** The signed-in user plus their effective permissions (the front end uses them to show/hide features). */
    @Transactional(readOnly = true)
    public MeResponse me(String email) {
        User user = userRepository.findWithAuthoritiesByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        List<String> permissions = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .filter(com.elearning.rbac.entity.Permission::isActive)
                .map(com.elearning.rbac.entity.Permission::getName)
                .filter(com.elearning.tenant.TenantUrls::visible)
                .distinct().sorted().toList();
        return new MeResponse(UserResponse.from(user), permissions, accountService.avatarUrl(user));
    }

    public record MeResponse(UserResponse user, List<String> permissions, String avatarUrl) {
    }

    // ---------- admin ----------

    /** Admin adds a user; without a password a temporary one is generated and returned once. */
    @Transactional
    public com.elearning.user.dto.AccountDtos.CreatedUserResponse create(com.elearning.user.dto.AccountDtos.AdminCreateUserRequest r) {
        String email = r.email().trim().toLowerCase();
        if (userRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        limits.checkUsers();
        String password = r.password() == null || r.password().isBlank() ? temporaryPassword() : r.password();
        Set<Long> roleIds = r.roleIds() == null || r.roleIds().isEmpty()
                ? Set.of(roleRepository.findByName(RoleNames.STUDENT).orElseThrow().getId()) : r.roleIds();
        List<Role> roles = roleRepository.findAllById(roleIds);
        if (roles.size() != roleIds.size()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role id");

        User user = new User();
        user.setFullName(r.fullName().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus(AccountStatus.ACTIVE);
        user.setRoles(new HashSet<>(roles));
        userRepository.save(user);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.UserCreated, user.getId(), null, UserResponse.from(user));
        if (!Boolean.FALSE.equals(r.sendWelcomeEmail()) && (r.password() == null || r.password().isBlank())) passwordResets.sendWelcome(user);
        return new com.elearning.user.dto.AccountDtos.CreatedUserResponse(accountService.toProfile(user),
                r.password() == null || r.password().isBlank() ? password : null);
    }

    @Transactional
    public com.elearning.user.dto.AccountDtos.ProfileResponse update(Long id, com.elearning.user.dto.AccountDtos.AdminUpdateUserRequest r) {
        User user = find(id);
        if (user.hasRole(RoleNames.SYSTEM_OWNER)) com.elearning.owner.OwnerGuard.requireOwner("Only a system owner can change a system owner's details");
        String email = r.email().trim().toLowerCase();
        if (!email.equals(user.getEmail()) && userRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        user.setFullName(r.fullName().trim());
        user.setEmail(email);
        user.setHeadline(r.headline() == null || r.headline().isBlank() ? null : r.headline().trim());
        user.setPhone(r.phone() == null || r.phone().isBlank() ? null : r.phone().trim());
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.UserUpdated, user.getId(), null, UserResponse.from(user));
        return accountService.toProfile(user);
    }

    /** Sets a new password (or a generated one) and signs the user out everywhere. */
    @Transactional
    public com.elearning.user.dto.AccountDtos.PasswordResetResponse resetPassword(Long id, String newPassword) {
        User user = find(id);
        if (user.hasRole(RoleNames.SYSTEM_OWNER)) com.elearning.owner.OwnerGuard.requireOwner("Only a system owner can reset a system owner's password");
        boolean generated = newPassword == null || newPassword.isBlank();
        String password = generated ? temporaryPassword() : newPassword;
        user.setPasswordHash(passwordEncoder.encode(password));
        refreshTokenRepository.revokeAllForUser(user.getId());
        return new com.elearning.user.dto.AccountDtos.PasswordResetResponse(generated ? password : null);
    }

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    /** 12 characters, no look-alikes (0/O, 1/l), with a digit and a symbol. */
    private static String temporaryPassword() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) sb.append(chars.charAt(RANDOM.nextInt(chars.length())));
        return sb.append(RANDOM.nextInt(10)).append("!#$%".charAt(RANDOM.nextInt(4))).toString();
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<UserResponse> search(String q, String role, AccountStatus status,
                                                                     org.springframework.data.domain.Pageable pageable) {
        org.springframework.data.domain.Page<Long> ids = userRepository.searchIds(
                com.elearning.common.util.Paging.like(q), status, role == null || role.isBlank() ? null : role.trim(), pageable);
        if (ids.isEmpty()) return ids.map(id -> null);
        java.util.Map<Long, User> byId = new java.util.HashMap<>();
        userRepository.findWithRolesByIdIn(ids.getContent()).forEach(u -> byId.put(u.getId(), u));
        return ids.map(id -> UserResponse.from(byId.get(id)));
    }

    @Transactional
    public UserResponse assignRoles(Long userId, Set<Long> roleIds, String currentEmail) {
        if (roleIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A user needs at least one role");
        }
        List<Role> roles = roleRepository.findAllById(roleIds);
        if (roles.size() != roleIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role id");
        }
        User user = find(userId);
        boolean givesOrTakesOwner = user.hasRole(RoleNames.SYSTEM_OWNER) || roles.stream().anyMatch(r -> r.getName().equals(RoleNames.SYSTEM_OWNER));
        if (givesOrTakesOwner) com.elearning.owner.OwnerGuard.requireOwner("Only a system owner can give or take the SYSTEM_OWNER role");
        if (user.hasRole(RoleNames.SYSTEM_OWNER) && roles.stream().noneMatch(r -> r.getName().equals(RoleNames.SYSTEM_OWNER))
                && userRepository.countByRoleName(RoleNames.SYSTEM_OWNER) <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The system needs at least one owner");
        }
        boolean removingOwnAdmin = user.getEmail().equals(currentEmail)
                && user.hasRole(RoleNames.ADMIN)
                && roles.stream().noneMatch(r -> r.getName().equals(RoleNames.ADMIN));
        if (removingOwnAdmin) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot remove the ADMIN role from yourself");
        }
        user.setRoles(new HashSet<>(roles));
        UserResponse out = UserResponse.from(user);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.UserRolesChanged, user.getId(), null, out);
        return out;
    }

    @Transactional
    public UserResponse updateStatus(Long userId, AccountStatus status, String currentEmail) {
        User user = find(userId);
        if (user.getEmail().equals(currentEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot change your own status");
        }
        if (user.hasRole(RoleNames.SYSTEM_OWNER)) com.elearning.owner.OwnerGuard.requireOwner("Only a system owner can disable a system owner");
        user.setStatus(status);
        if (status != AccountStatus.ACTIVE) {
            refreshTokenRepository.revokeAllForUser(user.getId());
        }
        UserResponse out = UserResponse.from(user);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.UserStatusChanged, user.getId(), null, out);
        return out;
    }

    private User find(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private User findByEmail(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
