package com.carejourney.service;

import com.carejourney.entity.AdminAuditLog;
import com.carejourney.entity.AuditAction;
import com.carejourney.repository.AdminAuditLogRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Records and queries immutable audit trail entries for admin edits and deletions.
 */
@Service
public class AdminAuditService {

    private final AdminAuditLogRepository auditLogRepository;

    public AdminAuditService(AdminAuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(AuditAction action, String entityType, Long entityId, String summary) {
        record(currentAdminEmail(), action, entityType, entityId, summary);
    }

    @Transactional
    public void record(String adminEmail, AuditAction action, String entityType, Long entityId, String summary) {
        AdminAuditLog entry = new AdminAuditLog();
        entry.setTime(LocalDateTime.now());
        entry.setAdminEmail(adminEmail != null && !adminEmail.isBlank() ? adminEmail.trim() : currentAdminEmail());
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        if (summary != null && summary.length() > 500) {
            entry.setSummary(summary.substring(0, 500));
        } else {
            entry.setSummary(summary);
        }
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public List<AdminAuditLog> findRecent() {
        return auditLogRepository.findTop200ByOrderByTimeDesc();
    }

    public static String currentAdminEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "system@carejourney.in";
    }
}
