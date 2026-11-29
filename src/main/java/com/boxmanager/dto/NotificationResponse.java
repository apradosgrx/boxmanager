package com.boxmanager.dto;

import com.boxmanager.model.NotificationLog;

import java.time.LocalDateTime;

public record NotificationResponse(Long id, String recipientCode, String recipientName, String channel,
                                   String message, LocalDateTime sentAt) {

    public static NotificationResponse from(NotificationLog n) {
        return new NotificationResponse(n.getId(), n.getRecipient().getMemberCode(), n.getRecipient().getFullName(),
                n.getChannel(), n.getMessage(), n.getSentAt());
    }
}
