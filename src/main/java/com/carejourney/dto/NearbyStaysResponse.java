package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Public response payload for {@code GET /api/hospitals/{slug}/nearby-stays}.
 */
public record NearbyStaysResponse(
        String hospitalSlug,
        String hospitalName,
        boolean hasCoordinates,
        BigDecimal hospitalLatitude,
        BigDecimal hospitalLongitude,
        int radiusKm,
        List<Integer> radiusOptions,
        boolean available,
        boolean cached,
        List<NearbyStayDto> stays,
        String message
) {}
