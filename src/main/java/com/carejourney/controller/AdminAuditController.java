package com.carejourney.controller;

import com.carejourney.entity.AdminAuditLog;
import com.carejourney.service.AdminAuditService;
import com.carejourney.service.PaginationHelper;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Displays the paginated immutable admin audit log for tour and patient edit/delete actions.
 */
@Controller
@RequestMapping("/admin/audit")
public class AdminAuditController {

    private final AdminAuditService auditService;

    public AdminAuditController(AdminAuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public String viewAuditLog(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            Model model) {
        Page<AdminAuditLog> auditPage = PaginationHelper.toPage(auditService.findRecent(), page, size);
        model.addAttribute("logs", auditPage.getContent());
        model.addAttribute("auditPage", auditPage);
        return "admin/audit";
    }
}
