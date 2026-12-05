package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * City-specific tourism tours, recovery stays, and airport transfer options.
 */
public record TourismCityDto(
        String citySlug,
        String cityName,
        List<TourItemDto> inCityTours,
        List<TourItemDto> outOfCityTours,
        List<StayItemDto> stays
) {
    public record TourItemDto(
            Long id,
            String name,
            String type,
            String recoveryLevel,
            boolean companionFriendly,
            Integer priceInr,
            String formattedConverted,
            String formattedInr,
            String description,
            String duration
    ) {}

    public record StayItemDto(
            Long id,
            String name,
            String type,
            BigDecimal distanceKm,
            Integer pricePerNightInr,
            String formattedConverted,
            String formattedInr
    ) {}
}
