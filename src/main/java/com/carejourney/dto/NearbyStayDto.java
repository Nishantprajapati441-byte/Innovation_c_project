package com.carejourney.dto;

import java.math.BigDecimal;

/**
 * Public accommodation item discovered near a published CareJourney hospital via Geoapify Places API.
 * Only verified provider fields are populated; ratings, prices, phone numbers, and fake links are never invented.
 */
public record NearbyStayDto(
        String name,
        String categoryCode,
        String address,
        double distanceKm,
        BigDecimal latitude,
        BigDecimal longitude,
        String websiteUrl
) {}
