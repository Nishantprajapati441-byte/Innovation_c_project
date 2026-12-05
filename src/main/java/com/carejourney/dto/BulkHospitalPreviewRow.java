package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Represents one parsed row from the bulk CSV hospital import upload,
 * including row-level validation errors for preview before committing.
 */
public record BulkHospitalPreviewRow(
        int rowNumber,
        String name,
        String cityName,
        String address,
        boolean jci,
        boolean nabh,
        BigDecimal rating,
        Integer beds,
        String status,
        Integer kneePriceInr,
        Integer heartPriceInr,
        Integer kneePriceMaxInr,
        Integer heartPriceMaxInr,
        boolean priceOnRequest,
        String sourceNote,
        List<String> errors
) {
    public boolean isValid() {
        return errors == null || errors.isEmpty();
    }
}
