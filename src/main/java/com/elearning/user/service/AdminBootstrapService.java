package com.elearning.user.service;

import com.elearning.rbac.entity.RoleNames;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminBootstrapService {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public void createInitialAdmin(String email, String password, String fullName) {
        if (email == null || email.isBlank() || password == null || password.length() < 8) {
            throw new IllegalStateException(
                    "ADMIN_BOOTSTRAP_EMAIL and a password of at least 8 characters are required");
        }
        String normalized = email.trim().toLowerCase();
        if (userRepository.findByEmail(normalized).isPresent()) {
            log.info("Admin bootstrap skipped: {} already exists", normalized);
            return;
        }
        User admin = new User();
        admin.setFullName(fullName);
        admin.setEmail(normalized);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setStatus(AccountStatus.ACTIVE);
        admin.getRoles().add(roleRepository.findByName(RoleNames.ADMIN)
                .orElseThrow(() -> new IllegalStateException("Seeded ADMIN role missing")));
        userRepository.save(admin);
        log.info("Initial admin created: {}", normalized);
    }
}
