package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.AuditEntryResponse;
import com.boxmanager.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/audit")
@Tag(name = "Audit log")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @Operation(summary = "Audit entries, newest first (FINANCE, SYS_ADMIN)")
    public List<AuditEntryResponse> list(@ActingUser Long actorId) {
        return auditService.list(actorId).stream().map(AuditEntryResponse::from).toList();
    }
}
