package com.carejourney.dto;

/**
 * Spring application event published whenever a new PatientRequest is saved,
 * enabling live SSE notifications in the admin dashboard.
 */
public record PatientRequestCreatedEvent(
        Long id,
        String name,
        String country,
        String treatmentName,
        String createdAt
) {}
