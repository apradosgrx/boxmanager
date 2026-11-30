package com.boxmanager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The admin edits a person's name and contact details. */
public record UpdateUserRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @NotBlank @Email String email,
        @Pattern(regexp = "^$|^[+0-9 ]{6,20}$", message = "must be 6-20 digits, spaces or +") String phone) {
}
