package com.carejourney.dto;

import java.util.List;

/**
 * Structured multi-currency travel budget estimation payload showing ranges,
 * per-person/daily averages, 8-category breakdown, and Budget/Standard/Premium tier comparison.
 */
public record TravelBudgetResponse(
        String selectedCurrency,
        String selectedBudgetTier,
        String selectedAccommodationTier,
        int totalPersons,
        int travelDays,
        int selectedDestinationCount,
        int nearbyExcursionCount,
        long totalMinInr,
        long totalMaxInr,
        String totalRangeInr,
        String totalRangeConverted,
        long perPersonMinInr,
        long perPersonMaxInr,
        String perPersonRangeConverted,
        long dailyMinInr,
        long dailyMaxInr,
        String dailyRangeConverted,
        List<CategoryLine> breakdown,
        List<TierSummary> tierComparisons,
        String ratesUpdatedAt,
        String medicalSeparationNote,
        String indicativeDisclaimer
) {
    public record CategoryLine(
            String key,
            String label,
            long minInr,
            long maxInr,
            long minConverted,
            long maxConverted,
            String formattedRangeConverted,
            String formattedRangeInr,
            String assumptionNote
    ) {}

    public record TierSummary(
            String tierCode,
            String tierLabel,
            long minInr,
            long maxInr,
            String formattedRangeConverted,
            String formattedRangeInr
    ) {}
}
