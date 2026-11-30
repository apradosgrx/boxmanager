package com.boxmanager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new client signs up on the website. The email is also the login name. */
public record RegisterClientRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @NotBlank @Email @Size(max = 120) String email,
        @Pattern(regexp = "^$|^[+0-9 ]{6,20}$", message = "must be 6-20 digits, spaces or +") String phone,
        @NotBlank @Size(min = 8, max = 72, message = "must have between 8 and 72 characters") String password,
        @NotBlank String confirmPassword) {
}
