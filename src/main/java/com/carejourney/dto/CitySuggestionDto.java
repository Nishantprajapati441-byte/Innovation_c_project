package com.carejourney.dto;

import java.math.BigDecimal;

/**
 * Autocomplete city suggestion with geographic center and optional bounding box
 * returned by the backend city search service (Geoapify Geocoding + CareJourney hubs).
 */
public record CitySuggestionDto(
        String name,
        String displayName,
        String state,
        String country,
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal minLat,
        BigDecimal maxLat,
        BigDecimal minLon,
        BigDecimal maxLon,
        String careJourneyCitySlug,
        String source
) {}
