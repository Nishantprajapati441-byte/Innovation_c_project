package com.carejourney.dto;

import java.time.LocalDateTime;

/**
 * Normalized hospital treatment price record returned by PriceProvider implementations
 * (either the local MySQL/PostgreSQL database or a future external partner-hospital API).
 */
public record HospitalPrice(
        Long hospitalId,
        String hospitalSlug,
        Long treatmentId,
        String treatmentSlug,
        String treatmentName,
        String treatmentNameFr,
        String treatmentNameAr,
        boolean transplant,
        Integer priceInr,
        Integer priceMaxInr,
        boolean priceOnRequest,
        String sourceNote,
        boolean samplePrice,
        boolean stale,
        LocalDateTime lastUpdatedAt,
        Integer stayDays,
        Integer recoveryDays
) {}
