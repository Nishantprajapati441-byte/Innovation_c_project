package com.carejourney.dto;

import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalCategory;
import com.carejourney.entity.HospitalStatus;

import java.math.BigDecimal;

/**
 * Lightweight projection DTO for the Admin Map Dashboard (/admin/map).
 * Intentionally excludes private hospital desk contact details and patient data,
 * and avoids loading lazy hospital associations.
 */
public record AdminMapHospitalDto(
        Long id,
        String name,
        String slug,
        Long cityId,
        String cityName,
        HospitalStatus status,
        HospitalCategory category,
        BigDecimal latitude,
        BigDecimal longitude,
        String publicAddress,
        boolean hasValidCoordinates,
        boolean sampleData
) {
    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LON = new BigDecimal("-180");
    private static final BigDecimal MAX_LON = new BigDecimal("180");

    public AdminMapHospitalDto(
            Long id,
            String name,
            String slug,
            Long cityId,
            String cityName,
            HospitalStatus status,
            boolean jciAccredited,
            boolean nabhAccredited,
            BigDecimal rating,
            BigDecimal latitude,
            BigDecimal longitude,
            String formattedAddress,
            String address,
            boolean sampleData) {
        this(
                id,
                name,
                slug,
                cityId,
                cityName,
                status,
                Hospital.computeCategory(jciAccredited, nabhAccredited, rating),
                isValidCoordinatePair(latitude, longitude) ? latitude : null,
                isValidCoordinatePair(latitude, longitude) ? longitude : null,
                (formattedAddress != null && !formattedAddress.isBlank()) ? formattedAddress : address,
                isValidCoordinatePair(latitude, longitude),
                sampleData
        );
    }

    public static boolean isValidCoordinatePair(BigDecimal lat, BigDecimal lon) {
        if (lat == null || lon == null) {
            return false;
        }
        return lat.compareTo(MIN_LAT) >= 0 && lat.compareTo(MAX_LAT) <= 0
                && lon.compareTo(MIN_LON) >= 0 && lon.compareTo(MAX_LON) <= 0;
    }

    public String getStatusName() {
        return status != null ? status.name() : "DRAFT";
    }

    public String getCategoryLabel() {
        return category != null ? category.getLabel() : "Value";
    }
}
