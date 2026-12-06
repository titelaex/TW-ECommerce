package com.ecommerce.userservice.dto;

import com.ecommerce.userservice.domain.Role;
import jakarta.validation.constraints.NotNull;

public record ChangeRoleRequest(@NotNull Role role) {
}
