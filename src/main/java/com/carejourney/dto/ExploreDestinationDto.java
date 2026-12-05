package com.carejourney.dto;

import java.math.BigDecimal;

/**
 * Localized Explore India destination payload for REST and Thymeleaf rendering.
 */
public record ExploreDestinationDto(
        String slug,
        String citySlug,
        String cityName,
        String name,
        String categoryCode,
        String categoryLabel,
        String summary,
        BigDecimal latitude,
        BigDecimal longitude,
        String imagePath,
        String recoveryLevel,
        boolean nearbyExcursion,
        boolean matchesGateway
) {}
