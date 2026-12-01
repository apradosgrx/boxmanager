package com.boxmanager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A client edits their own name, phone and reminder choice on "My profile". */
public record UpdateProfileRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @Pattern(regexp = "^$|^[+0-9 ]{6,20}$", message = "must be 6-20 digits, spaces or +") String phone,
        Boolean remindersEnabled, // null (checkbox not sent) means "off"
        Boolean showOnLeaderboard) {
}
