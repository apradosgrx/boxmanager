package com.boxmanager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The password form on "My profile". The passwords are never sent back to the page. */
public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank @Size(min = 8, max = 72, message = "must have between 8 and 72 characters") String newPassword,
        @NotBlank String confirmPassword) {
}
