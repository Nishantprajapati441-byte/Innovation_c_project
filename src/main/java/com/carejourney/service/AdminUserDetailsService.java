package com.carejourney.service;

import com.carejourney.entity.AdminUser;
import com.carejourney.repository.AdminUserRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Loads AdminUser records for Spring Security authentication,
 * enforcing the 15-minute account lock when lockedUntil is in the future.
 */
@Service
public class AdminUserDetailsService implements UserDetailsService {

    private final AdminUserRepository adminUserRepository;

    public AdminUserDetailsService(AdminUserRepository adminUserRepository) {
        this.adminUserRepository = adminUserRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        AdminUser admin = adminUserRepository.findByEmailIgnoreCase(email == null ? "" : email.trim())
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));

        boolean isLocked = admin.getLockedUntil() != null
                && admin.getLockedUntil().isAfter(LocalDateTime.now());

        return User.withUsername(admin.getEmail())
                .password(admin.getPasswordHash())
                .authorities(admin.getRole())
                .accountLocked(isLocked)
                .build();
    }
}
