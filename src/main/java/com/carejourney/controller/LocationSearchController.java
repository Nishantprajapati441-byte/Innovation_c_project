package com.carejourney.controller;

import com.carejourney.dto.LocationSearchResponse;
import com.carejourney.service.GeoapifyGeocodingService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-protected geocoding endpoint used for hospital location management.
 * Protected by {@code ROLE_ADMIN} in {@link com.carejourney.config.SecurityConfig}
 * so the application never acts as an unrestricted public proxy to Geoapify.
 */
@RestController
@RequestMapping("/api/locations")
public class LocationSearchController {

    private final GeoapifyGeocodingService geocodingService;

    public LocationSearchController(GeoapifyGeocodingService geocodingService) {
        this.geocodingService = geocodingService;
    }

    @GetMapping("/search")
    public ResponseEntity<LocationSearchResponse> searchLocation(
            @RequestParam(name = "address", required = false) String address) {

        GeoapifyGeocodingService.SearchOutcome outcome = geocodingService.search(address);
        HttpStatus status = switch (outcome.status()) {
            case FOUND, NOT_FOUND -> HttpStatus.OK;
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };

        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(outcome.response());
    }
}
