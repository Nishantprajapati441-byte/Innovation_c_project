package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Safe public route summary returned by {@code GET /api/explore/route}.
 * Distance and duration are populated strictly when supported by actual Geoapify routing data.
 */
public record ExploreRouteDto(
        boolean available,
        boolean cached,
        BigDecimal distanceKm,
        Integer durationMinutes,
        List<List<Double>> polylineLatLon,
        String message
) {
    public static ExploreRouteDto unavailable(String message) {
        return new ExploreRouteDto(false, false, null, null, List.of(), message);
    }
}
