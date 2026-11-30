package com.boxmanager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The front desk registers a client. Text is trimmed before it is checked. */
public record RegisterMemberRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @NotBlank @Pattern(regexp = EmailRules.PATTERN, message = EmailRules.MESSAGE) @Size(max = 120) String email,
        @Pattern(regexp = "^$|^[+0-9 ]{6,20}$", message = "must be 6-20 digits, spaces or +") String phone) {

    public RegisterMemberRequest {
        firstName = EmailRules.strip(firstName);
        lastName = EmailRules.strip(lastName);
        email = EmailRules.strip(email);
        phone = EmailRules.strip(phone);
    }
}
