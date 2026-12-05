package com.carejourney.config;

import com.carejourney.repository.AdminUserRepository;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Tracks failed admin login attempts and locks the account for 15 minutes
 * after 5 consecutive failures; resets counters on successful authentication.
 */
@Component
public class AdminAuthEventListener {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final int LOCK_DURATION_MINUTES = 15;

    private final AdminUserRepository adminUserRepository;

    public AdminAuthEventListener(AdminUserRepository adminUserRepository) {
        this.adminUserRepository = adminUserRepository;
    }

    @EventListener
    @Transactional
    public void onAuthenticationFailure(AuthenticationFailureBadCredentialsEvent event) {
        String email = event.getAuthentication().getName();
        if (email == null || email.isBlank()) {
            return;
        }
        adminUserRepository.findByEmailIgnoreCase(email.trim()).ifPresent(admin -> {
            int nextAttempts = admin.getFailedAttempts() + 1;
            admin.setFailedAttempts(nextAttempts);
            if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
                admin.setLockedUntil(LocalDateTime.now().plusMinutes(LOCK_DURATION_MINUTES));
            }
            adminUserRepository.save(admin);
        });
    }

    @EventListener
    @Transactional
    public void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        String email = event.getAuthentication().getName();
        if (email == null || email.isBlank()) {
            return;
        }
        adminUserRepository.findByEmailIgnoreCase(email.trim()).ifPresent(admin -> {
            if (admin.getFailedAttempts() > 0 || admin.getLockedUntil() != null) {
                admin.setFailedAttempts(0);
                admin.setLockedUntil(null);
                adminUserRepository.save(admin);
            }
        });
    }
}
