package com.carejourney.repository;

import com.carejourney.entity.Visit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * Spring Data JPA repository for anonymous page-visit analytics.
 */
public interface VisitRepository extends JpaRepository<Visit, Long> {

    @Query("SELECT v.region, COUNT(v) FROM Visit v GROUP BY v.region ORDER BY COUNT(v) DESC")
    List<Object[]> countByRegion();

    @Query("SELECT v.language, COUNT(v) FROM Visit v GROUP BY v.language ORDER BY COUNT(v) DESC")
    List<Object[]> countByLanguage();

    @Query("SELECT v.currency, COUNT(v) FROM Visit v GROUP BY v.currency ORDER BY COUNT(v) DESC")
    List<Object[]> countByCurrency();

    @Query("SELECT v.path, COUNT(v) FROM Visit v GROUP BY v.path ORDER BY COUNT(v) DESC")
    List<Object[]> countByPath();
}
