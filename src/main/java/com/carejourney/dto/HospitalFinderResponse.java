package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Response payload returned by GET /api/hospitals for the city-first finder.
 */
public record HospitalFinderResponse(
        String citySlug,
        String cityName,
        String currency,
        List<TreatmentHeaderDto> treatments,
        List<HospitalItemDto> hospitals,
        CostComparisonDto comparison,
        TourismCityDto tourism,
        boolean hasTransplantSelected,
        String transplantNotice
) {
    public record TreatmentHeaderDto(
            Long id,
            String slug,
            String name,
            boolean selected,
            String categoryLabel,
            boolean isTransplant
    ) {}

    public record TreatmentPriceDto(
            Long treatmentId,
            String treatmentSlug,
            Integer priceInr,
            Integer priceMaxInr,
            boolean priceOnRequest,
            Long convertedAmount,
            String formattedConverted,
            String formattedInr,
            String sourceNote,
            boolean samplePrice,
            boolean stale,
            String lastUpdatedDate,
            Integer stayDays,
            Integer recoveryDays
    ) {}

    public record FacilityTagDto(
            String key,
            String label,
            boolean highlighted
    ) {}

    public record HospitalItemDto(
            Long id,
            String slug,
            String name,
            String category,
            String categoryCode,
            List<String> accreditations,
            BigDecimal rating,
            Integer beds,
            String coverPhoto,
            boolean sampleData,
            List<FacilityTagDto> facilities,
            List<TreatmentPriceDto> prices,
            Integer sortPriceInr,
            String address,
            BigDecimal latitude,
            BigDecimal longitude,
            String cityName,
            String locality,
            String dataSource,
            boolean metricsVerified
    ) {}
}
