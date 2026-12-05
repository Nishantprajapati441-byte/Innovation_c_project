package com.carejourney.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * Minimal GeoJSON DTO mapping the response from Geoapify Places API v2
 * ({@code /v2/places}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GeoapifyPlacesResponse(List<Feature> features) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Feature(Properties properties, Geometry geometry) {

        public BigDecimal resolveLatitude() {
            BigDecimal raw = properties != null ? properties.lat() : null;
            if (raw == null && geometry != null && geometry.coordinates() != null && geometry.coordinates().size() >= 2) {
                raw = geometry.coordinates().get(1);
            }
            return raw != null ? raw.setScale(7, RoundingMode.HALF_UP) : null;
        }

        public BigDecimal resolveLongitude() {
            BigDecimal raw = properties != null ? properties.lon() : null;
            if (raw == null && geometry != null && geometry.coordinates() != null && !geometry.coordinates().isEmpty()) {
                raw = geometry.coordinates().get(0);
            }
            return raw != null ? raw.setScale(7, RoundingMode.HALF_UP) : null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Properties(
            @JsonProperty("place_id") String placeId,
            String name,
            String formatted,
            @JsonProperty("address_line1") String addressLine1,
            @JsonProperty("address_line2") String addressLine2,
            String city,
            String state,
            BigDecimal lat,
            BigDecimal lon,
            Double distance,
            List<String> categories,
            String website,
            Map<String, Object> contact,
            Map<String, Object> datasource
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Geometry(
            String type,
            List<BigDecimal> coordinates
    ) {}
}
