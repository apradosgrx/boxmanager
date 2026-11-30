package com.boxmanager.dto;

import jakarta.validation.constraints.NotBlank;

/** The password form on "My profile". The passwords are never sent back to the page. */
public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @ValidPassword String newPassword,
        @NotBlank String confirmPassword) {
}
