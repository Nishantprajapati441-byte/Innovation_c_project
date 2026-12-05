package com.carejourney.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Minimal GeoJSON DTO mapping the response from Geoapify Geocoding API v1
 * ({@code /v1/geocode/search}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GeoapifyGeocodeResponse(List<Feature> features) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Feature(Properties properties, Geometry geometry, List<BigDecimal> bbox) {

        public Feature(Properties properties, Geometry geometry) {
            this(properties, geometry, null);
        }

        public BigDecimal resolveLatitude() {
            BigDecimal raw = properties != null ? properties.lat() : null;
            if (raw == null && geometry != null && geometry.coordinates() != null && geometry.coordinates().size() >= 2) {
                raw = geometry.coordinates().get(1);
            }
            return normalizeCoordinate(raw);
        }

        public BigDecimal resolveLongitude() {
            BigDecimal raw = properties != null ? properties.lon() : null;
            if (raw == null && geometry != null && geometry.coordinates() != null && !geometry.coordinates().isEmpty()) {
                raw = geometry.coordinates().get(0);
            }
            return normalizeCoordinate(raw);
        }

        public String resolveFormattedAddress() {
            return properties != null ? properties.formatted() : null;
        }

        private static BigDecimal normalizeCoordinate(BigDecimal value) {
            return value != null ? value.setScale(7, RoundingMode.HALF_UP) : null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Properties(
            String formatted,
            String city,
            String state,
            String country,
            BigDecimal lat,
            BigDecimal lon,
            @JsonProperty("country_code") String countryCode
    ) {
        public Properties(String formatted, BigDecimal lat, BigDecimal lon, String countryCode) {
            this(formatted, null, null, null, lat, lon, countryCode);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Geometry(
            String type,
            List<BigDecimal> coordinates
    ) {}
}
