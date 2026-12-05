package com.carejourney.repository;

import com.carejourney.entity.ExploreDestination;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for verified Explore India destinations.
 */
public interface ExploreDestinationRepository extends JpaRepository<ExploreDestination, Long> {

    List<ExploreDestination> findByActiveTrueOrderByNearbyExcursionAscNameEnAsc();

    Optional<ExploreDestination> findBySlugAndActiveTrue(String slug);
}
