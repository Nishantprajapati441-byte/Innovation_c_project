package com.carejourney.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Combined public city hospital discovery payload separating CareJourney Verified Hospitals
 * (from CareJourney's MySQL database) from External Place Data discovered via Geoapify Places.
 */
public record CityHospitalDiscoveryResponse(
        String cityQuery,
        String cityName,
        BigDecimal cityLatitude,
        BigDecimal cityLongitude,
        BigDecimal minLat,
        BigDecimal maxLat,
        BigDecimal minLon,
        BigDecimal maxLon,
        List<HospitalFinderResponse.HospitalItemDto> verifiedHospitals,
        List<DiscoveredHospitalDto> discoveredHospitals,
        boolean externalAvailable,
        boolean externalCached,
        boolean externalQuotaExceeded,
        String externalError,
        String externalDisclaimer
) {}
