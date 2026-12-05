package com.carejourney.repository;

import com.carejourney.entity.HomeCost;
import com.carejourney.entity.Region;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for indicative home-country treatment costs by region.
 */
public interface HomeCostRepository extends JpaRepository<HomeCost, Long> {

    Optional<HomeCost> findByTreatmentIdAndRegion(Long treatmentId, Region region);

    List<HomeCost> findAllByOrderByTreatmentNameAscRegionAsc();

    long countBySampleDataTrue();
}
