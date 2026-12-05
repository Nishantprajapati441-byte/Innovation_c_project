package com.carejourney.repository;

import com.carejourney.entity.Facility;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for Hospital Facility amenities.
 */
public interface FacilityRepository extends JpaRepository<Facility, Long> {

    Optional<Facility> findByKey(String key);

    List<Facility> findAllByOrderByLabelEnAsc();
}
