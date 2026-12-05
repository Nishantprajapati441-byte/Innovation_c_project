package com.carejourney.repository;

import com.carejourney.entity.ExchangeRate;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for cached currency exchange rates.
 */
public interface ExchangeRateRepository extends JpaRepository<ExchangeRate, String> {
}
