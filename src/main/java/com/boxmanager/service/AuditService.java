package com.boxmanager.service;

import com.boxmanager.model.AuditEntry;
import com.boxmanager.model.Role;
import com.boxmanager.repository.AuditEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Writes and reads the audit trail for prices, payments, invoices and pay rules. */
@Service
@Transactional
public class AuditService {

    private final AuditEntryRepository entries;
    private final AccessControl access;
    private final Clock clock;

    public AuditService(AuditEntryRepository entries, AccessControl access, Clock clock) {
        this.entries = entries;
        this.access = access;
        this.clock = clock;
    }

    public AuditEntry record(String userName, String action, String entity, String oldValue, String newValue) {
        return entries.save(new AuditEntry(userName, action, entity, oldValue, newValue, LocalDateTime.now(clock)));
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> list(Long actorId) {
        access.require(actorId, Role.FINANCE, Role.SYS_ADMIN);
        return entries.findAllByOrderByTimestampDesc();
    }
}
