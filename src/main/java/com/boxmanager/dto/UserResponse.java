package com.boxmanager.dto;

import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;

/** A staff user without the password hash. */
public record UserResponse(Long id, String username, String displayName, Role role) {

    public static UserResponse from(AppUser user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }
}
