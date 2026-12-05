package com.carejourney.dto;

import java.util.List;
import java.util.Map;

/**
 * Input payload for computing indicative tourism and travel expenses separately from medical fees.
 */
public record TravelBudgetRequest(
        String citySlug,
        String hospitalSlug,
        String currency,
        String budgetTier,
        String accommodationTier,
        Integer travellers,
        Integer companions,
        Integer travelDays,
        List<String> destinationSlugs,
        Map<String, CategoryOverride> overrides
) {
    public record CategoryOverride(Long minInr, Long maxInr) {}
}
