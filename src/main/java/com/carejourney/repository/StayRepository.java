package com.carejourney.repository;

import com.carejourney.entity.Stay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data JPA repository for nearby hotels and serviced apartments.
 */
public interface StayRepository extends JpaRepository<Stay, Long> {

    List<Stay> findByCityIdOrderByDistanceKmAsc(Long cityId);

    List<Stay> findByHospitalIdOrderByDistanceKmAsc(Long hospitalId);

    List<Stay> findAllByOrderByCityNameAscNameAsc();

    long countByCityId(Long cityId);
}
