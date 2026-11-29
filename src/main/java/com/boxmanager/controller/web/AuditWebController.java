package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.AuditEntryResponse;
import com.boxmanager.service.AuditService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Audit log page (FINANCE, SYS_ADMIN): every new invoice, payment, plan upgrade, applied pay rule and
 * role change, newest first. The optional {@code action} filter only narrows what is shown.
 */
@Controller
@RequestMapping("/audit")
public class AuditWebController {

    private final AuditService auditService;

    public AuditWebController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @RequestParam(required = false) String action, Model model) {
        List<AuditEntryResponse> all = auditService.list(actorId).stream().map(AuditEntryResponse::from).toList();
        boolean filtered = action != null && !action.isBlank();
        model.addAttribute("entries", filtered ? all.stream().filter(e -> e.action().equals(action)).toList() : all);
        model.addAttribute("actions", all.stream().map(AuditEntryResponse::action).distinct().sorted().toList());
        model.addAttribute("action", filtered ? action : null);
        model.addAttribute("totalCount", all.size());
        return "audit/list";
    }
}
