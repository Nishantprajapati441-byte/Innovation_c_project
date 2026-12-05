package com.carejourney.repository;

import com.carejourney.entity.AdminAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data JPA repository for reading and appending admin audit logs.
 */
public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {

    List<AdminAuditLog> findTop200ByOrderByTimeDesc();
}
