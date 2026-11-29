package com.boxmanager.dto;

import com.boxmanager.model.AuditEntry;

import java.time.LocalDateTime;

public record AuditEntryResponse(Long id, String userName, String action, String entity,
                                 String oldValue, String newValue, LocalDateTime timestamp) {

    public static AuditEntryResponse from(AuditEntry e) {
        return new AuditEntryResponse(e.getId(), e.getUserName(), e.getAction(), e.getEntity(),
                e.getOldValue(), e.getNewValue(), e.getTimestamp());
    }
}
