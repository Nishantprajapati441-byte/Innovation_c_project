package com.carejourney.dto;

import java.util.List;

/**
 * Lightweight hospital option returned by GET /api/hospitals/options
 * for the quote form's multi-select preferred hospitals checklist.
 */
public record HospitalOptionDto(
        Long id,
        String slug,
        String name,
        String citySlug,
        String cityName,
        String category,
        String categoryCode,
        List<String> accreditations,
        String formattedPrice,
        String formattedInr,
        boolean priceOnRequest
) {}
