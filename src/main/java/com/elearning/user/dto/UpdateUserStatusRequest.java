package com.elearning.user.dto;

import com.elearning.user.entity.AccountStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(@NotNull AccountStatus status) {
}
