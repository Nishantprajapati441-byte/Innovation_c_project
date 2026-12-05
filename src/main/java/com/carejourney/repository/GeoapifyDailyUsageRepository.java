package com.carejourney.repository;

import com.carejourney.entity.GeoapifyDailyUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

/**
 * Spring Data JPA repository for {@link GeoapifyDailyUsage}.
 */
public interface GeoapifyDailyUsageRepository extends JpaRepository<GeoapifyDailyUsage, LocalDate> {
}
