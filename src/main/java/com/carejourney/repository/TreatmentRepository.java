package com.carejourney.repository;

import com.carejourney.entity.Treatment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for Treatment types.
 */
public interface TreatmentRepository extends JpaRepository<Treatment, Long> {

    Optional<Treatment> findBySlug(String slug);

    Optional<Treatment> findByNameIgnoreCase(String name);

    List<Treatment> findAllByOrderByCategoryAscNameAsc();

    List<Treatment> findAllByOrderByNameAsc();
}
