package com.carejourney.service;

/**
 * Enumerates Geoapify API operation types so credit tracking and cost
 * calculation can support multiple endpoints (e.g. Geocoding, Places) under
 * the shared daily {@link CreditGuard} budget.
 */
public enum GeoapifyOperation {
    GEOCODE,
    PLACES,
    ROUTING
}
