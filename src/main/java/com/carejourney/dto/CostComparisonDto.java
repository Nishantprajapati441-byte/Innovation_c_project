package com.carejourney.dto;

/**
 * Cost comparison data comparing home-country indicative average cost
 * against the cheapest published India price for a selected treatment and region.
 */
public record CostComparisonDto(
        String treatmentSlug,
        String treatmentName,
        String regionLabel,
        String currency,
        long homeCostConverted,
        String homeCostFormatted,
        String homeCostInrFormatted,
        long indiaCheapestConverted,
        String indiaCheapestFormatted,
        String indiaCheapestInrFormatted,
        int savingsPercent
) {}
