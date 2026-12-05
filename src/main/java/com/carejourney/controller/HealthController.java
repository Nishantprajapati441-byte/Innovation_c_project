package com.carejourney.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Map;

/**
 * Lightweight dependency-free health readiness endpoint for load balancers
 * and uptime monitors. Verifies database connectivity without exposing PII or config secrets.
 */
@RestController
public class HealthController {

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        try (Connection conn = dataSource.getConnection()) {
            if (conn.isValid(2)) {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Map.of("status", "UP", "database", "UP"));
            }
        } catch (Exception ignored) {
            // Do not expose internal JDBC error details on public health probe
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", "DOWN", "database", "DOWN"));
    }
}
