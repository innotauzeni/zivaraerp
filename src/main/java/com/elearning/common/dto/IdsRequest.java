package com.elearning.common.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record IdsRequest(@NotNull Set<Long> ids) {
}
