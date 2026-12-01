package com.boxmanager.dto;

import com.boxmanager.model.Role;
import jakarta.validation.constraints.NotNull;

/** The admin gives a staff member another role. */
public record ChangeRoleRequest(@NotNull Role role) {
}
