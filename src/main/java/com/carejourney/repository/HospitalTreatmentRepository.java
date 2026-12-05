package com.carejourney.repository;

import com.carejourney.entity.HospitalTreatment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for hospital-specific treatment pricing and stay metrics.
 */
public interface HospitalTreatmentRepository extends JpaRepository<HospitalTreatment, Long> {

    List<HospitalTreatment> findByHospitalId(Long hospitalId);

    Optional<HospitalTreatment> findByHospitalIdAndTreatmentId(Long hospitalId, Long treatmentId);

    long countBySamplePriceTrue();

    @Query("SELECT ht FROM HospitalTreatment ht " +
           "JOIN FETCH ht.hospital h " +
           "JOIN FETCH ht.treatment t " +
           "WHERE ht.lastUpdatedAt IS NOT NULL AND ht.lastUpdatedAt < :cutoff " +
           "ORDER BY ht.lastUpdatedAt ASC")
    List<HospitalTreatment> findStalePrices(@Param("cutoff") LocalDateTime cutoff);

    @Query("SELECT ht FROM HospitalTreatment ht " +
           "JOIN FETCH ht.hospital h " +
           "JOIN FETCH ht.treatment t " +
           "WHERE h.status = com.carejourney.entity.HospitalStatus.PUBLISHED")
    List<HospitalTreatment> findAllPublishedWithHospitalAndTreatment();

    @Query("SELECT MIN(ht.priceInr) FROM HospitalTreatment ht " +
           "WHERE ht.treatment.id = :treatmentId " +
           "AND ht.hospital.status = com.carejourney.entity.HospitalStatus.PUBLISHED " +
           "AND ht.priceOnRequest = false " +
           "AND ht.priceInr IS NOT NULL")
    Integer findCheapestPublishedPriceInr(@Param("treatmentId") Long treatmentId);
}
