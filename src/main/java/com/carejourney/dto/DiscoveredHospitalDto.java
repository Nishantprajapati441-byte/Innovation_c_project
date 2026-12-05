package com.carejourney.dto;

import java.math.BigDecimal;

/**
 * Public hospital place discovered from Geoapify Places API ({@code healthcare.hospital}).
 * Explicitly distinguished from CareJourney verified database hospitals.
 * Missing fields remain {@code null} and are never fabricated.
 */
public record DiscoveredHospitalDto(
        String placeId,
        String name,
        String address,
        String cityName,
        String category,
        BigDecimal latitude,
        BigDecimal longitude,
        Double distanceKm,
        String phone,
        String websiteUrl,
        boolean verifiedByCareJourney,
        String source,
        String externalLabel
) {}
