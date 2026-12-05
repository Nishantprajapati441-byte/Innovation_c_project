package com.carejourney.repository;

import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.RequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * Spring Data JPA repository for patient quote requests and admin analytics queries.
 */
public interface PatientRequestRepository extends JpaRepository<PatientRequest, Long> {

    List<PatientRequest> findAllByOrderByCreatedAtDesc();

    List<PatientRequest> findTop10ByOrderByCreatedAtDesc();

    long countByStatus(RequestStatus status);

    @Query("SELECT COUNT(DISTINCT LOWER(p.country)) FROM PatientRequest p")
    long countDistinctCountries();

    @Query("SELECT COALESCE(p.treatment.name, 'General'), COUNT(p) FROM PatientRequest p GROUP BY p.treatment.name")
    List<Object[]> countRequestsByTreatment();

    @Query("SELECT p.country, COUNT(p) FROM PatientRequest p GROUP BY p.country ORDER BY COUNT(p) DESC")
    List<Object[]> countRequestsByCountry();
}
