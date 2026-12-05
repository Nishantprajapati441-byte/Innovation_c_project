package com.carejourney.repository;

import com.carejourney.entity.SiteSetting;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for singleton SiteSetting configuration.
 */
public interface SiteSettingRepository extends JpaRepository<SiteSetting, Long> {
}
