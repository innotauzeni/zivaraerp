package com.elearning.user.dto;

import com.elearning.rbac.entity.Role;
import com.elearning.user.entity.AccountStatus;
import com.elearning.user.entity.User;

import java.time.LocalDateTime;
import java.util.List;

public record UserResponse(
        Long id,
        String fullName,
        String email,
        List<String> roles,
        AccountStatus status,
        LocalDateTime createdAt,
        LocalDateTime lastLoginAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(),
                user.getRoles().stream().map(Role::getName).sorted().toList(),
                user.getStatus(), user.getCreatedAt(), user.getLastLoginAt());
    }
}
