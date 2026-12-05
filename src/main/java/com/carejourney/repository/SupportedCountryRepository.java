package com.carejourney.repository;

import com.carejourney.entity.SupportedCountry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data JPA repository for admin-managed supported ISO 3166 countries.
 */
public interface SupportedCountryRepository extends JpaRepository<SupportedCountry, String> {

    List<SupportedCountry> findAllByOrderByNameAsc();

    List<SupportedCountry> findByEnabledTrue();
}
