package com.boxmanager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A new client signs up on the website. The email is also the login name. What the user typed is trimmed first
 * (a space before or after the e-mail is not a mistake worth showing); passwords are never trimmed.
 */
public record RegisterClientRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @NotBlank @Pattern(regexp = EmailRules.PATTERN, message = EmailRules.MESSAGE) @Size(max = 120) String email,
        @Pattern(regexp = "^$|^[+0-9 ]{6,20}$", message = "must be 6-20 digits, spaces or +") String phone,
        @ValidPassword String password,
        @NotBlank String confirmPassword,
        Boolean acceptWaiver,
        Boolean acceptPrivacy) {

    public RegisterClientRequest {
        firstName = EmailRules.strip(firstName);
        lastName = EmailRules.strip(lastName);
        email = EmailRules.strip(email);
        phone = EmailRules.strip(phone);
    }
}
