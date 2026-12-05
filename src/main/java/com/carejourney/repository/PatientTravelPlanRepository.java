package com.carejourney.repository;

import com.carejourney.entity.PatientTravelPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repository for persisted patient travel plans linked to PatientRequest records.
 */
public interface PatientTravelPlanRepository extends JpaRepository<PatientTravelPlan, Long> {

    Optional<PatientTravelPlan> findByPatientRequestId(Long patientRequestId);
}
