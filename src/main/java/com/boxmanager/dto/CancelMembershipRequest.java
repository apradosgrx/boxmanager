package com.boxmanager.dto;

import jakarta.validation.constraints.Size;

/** Cancelling a membership: the reason is optional, but it helps the gym to learn why people leave. */
public record CancelMembershipRequest(@Size(max = 200) String reason) {

    public CancelMembershipRequest {
        reason = reason == null ? null : reason.strip();
    }
}
