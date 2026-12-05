package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Clean JSON payload returned by {@code GET /api/locations/search}.
 * Preserves top-level primary match fields while exposing up to multiple suggestions.
 */
public record LocationSearchResponse(
        boolean success,
        String formattedAddress,
        BigDecimal latitude,
        BigDecimal longitude,
        String error,
        List<Suggestion> suggestions
) {

    public record Suggestion(
            String formattedAddress,
            BigDecimal latitude,
            BigDecimal longitude
    ) {}

    public static LocationSearchResponse ok(String formattedAddress, BigDecimal latitude, BigDecimal longitude) {
        Suggestion single = new Suggestion(formattedAddress, latitude, longitude);
        return new LocationSearchResponse(true, formattedAddress, latitude, longitude, null, List.of(single));
    }

    public static LocationSearchResponse ok(List<Suggestion> suggestions) {
        if (suggestions == null || suggestions.isEmpty()) {
            return fail("No matching location was found for the given address.");
        }
        Suggestion primary = suggestions.get(0);
        return new LocationSearchResponse(
                true,
                primary.formattedAddress(),
                primary.latitude(),
                primary.longitude(),
                null,
                List.copyOf(suggestions));
    }

    public static LocationSearchResponse fail(String error) {
        return new LocationSearchResponse(false, null, null, null, error, List.of());
    }
}
