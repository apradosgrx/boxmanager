package com.boxmanager.dto;

import jakarta.validation.constraints.NotNull;

public record BookingRequest(@NotNull Long memberId, @NotNull Long sessionId) {
}
