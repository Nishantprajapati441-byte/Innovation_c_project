package com.carejourney.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Subset of Geoapify {@code /v1/routing} response used for driving distance &amp; duration.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GeoapifyRouteResponse(List<Feature> features) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Feature(Properties properties, Geometry geometry) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Properties(Double distance, Double time) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Geometry(String type, Object coordinates) {}
}
