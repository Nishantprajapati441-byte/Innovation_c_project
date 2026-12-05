package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.GeoapifyGeocodeResponse;
import com.carejourney.dto.LocationSearchResponse;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.LocationCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

/**
 * Controller-independent geocoding service enforcing the exact lookup pipeline:
 * 1) validate/normalize query -> 2) check MySQL LocationCache -> 3) return cache
 * hit without spending credits -> 4) on miss, check CreditGuard & reserve estimated
 * credit -> 5) call Geoapify -> 6) persist only valid successful responses to
 * LocationCache -> 7) record success/failure telemetry safely under concurrency.
 */
@Service
public class GeoapifyGeocodingService {

    private static final Logger log = LoggerFactory.getLogger(GeoapifyGeocodingService.class);
    private static final int MIN_ADDRESS_LENGTH = 3;
    private static final int MAX_ADDRESS_LENGTH = 300;

    public enum SearchStatus {
        FOUND,
        NOT_FOUND,
        INVALID_INPUT,
        UNAVAILABLE
    }

    public record SearchOutcome(SearchStatus status, LocationSearchResponse response) {}

    private final GeoapifyClient geoapifyClient;
    private final GeoapifyProperties properties;
    private final LocationCacheService locationCacheService;
    private final CreditGuard creditGuard;
    private final ConcurrentHashMap<String, CompletableFuture<SearchOutcome>> inFlightRequests =
            new ConcurrentHashMap<>();

    public GeoapifyGeocodingService(
            GeoapifyClient geoapifyClient,
            GeoapifyProperties properties,
            LocationCacheService locationCacheService,
            CreditGuard creditGuard) {
        this.geoapifyClient = geoapifyClient;
        this.properties = properties;
        this.locationCacheService = locationCacheService;
        this.creditGuard = creditGuard;
    }

    public SearchOutcome search(String rawAddress) {
        // 1. Validate and normalize address query
        String normalized = LocationCacheService.normalizeQuery(rawAddress);
        if (normalized == null || normalized.length() < MIN_ADDRESS_LENGTH || normalized.length() > MAX_ADDRESS_LENGTH) {
            return new SearchOutcome(
                    SearchStatus.INVALID_INPUT,
                    LocationSearchResponse.fail("Please enter an address between 3 and 300 characters."));
        }
        if (containsControlCharacters(normalized)) {
            return new SearchOutcome(
                    SearchStatus.INVALID_INPUT,
                    LocationSearchResponse.fail("Address contains invalid characters."));
        }

        if (!properties.isEnabled()) {
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail("Geoapify location search is currently disabled."));
        }

        String cacheKey = LocationCacheService.buildCacheKey(normalized);
        CompletableFuture<SearchOutcome> createdFuture = new CompletableFuture<>();
        CompletableFuture<SearchOutcome> existingFuture = inFlightRequests.putIfAbsent(cacheKey, createdFuture);

        if (existingFuture != null) {
            SearchOutcome sharedOutcome = awaitInFlight(existingFuture);
            if (sharedOutcome.status() == SearchStatus.FOUND) {
                creditGuard.recordCacheHit();
            }
            return sharedOutcome;
        }

        try {
            SearchOutcome outcome = executePipeline(cacheKey, normalized);
            createdFuture.complete(outcome);
            return outcome;
        } catch (RuntimeException ex) {
            log.warn("Unexpected geocoding error [key={}]: {}",
                    LocationCacheService.shortKey(cacheKey), ex.getMessage());
            SearchOutcome fallback = new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail("Unable to complete location lookup."));
            createdFuture.complete(fallback);
            return fallback;
        } finally {
            inFlightRequests.remove(cacheKey, createdFuture);
        }
    }

    public LocationSearchResponse searchAddress(String rawAddress) {
        return search(rawAddress).response();
    }

    /**
     * Populates {@code latitude}, {@code longitude}, and {@code formattedAddress} on a
     * {@link Hospital} from its street address only when coordinates are not already populated.
     */
    public boolean populateMissingCoordinates(Hospital hospital) {
        if (hospital == null || hospital.getAddress() == null || hospital.getAddress().isBlank()) {
            return false;
        }
        if (hospital.getLatitude() != null
                && hospital.getLongitude() != null
                && hospital.getFormattedAddress() != null
                && !hospital.getFormattedAddress().isBlank()) {
            return false;
        }

        SearchOutcome outcome = search(hospital.getAddress());
        if (outcome.status() == SearchStatus.FOUND && outcome.response().success()) {
            hospital.setLatitude(outcome.response().latitude());
            hospital.setLongitude(outcome.response().longitude());
            hospital.setFormattedAddress(outcome.response().formattedAddress());
            return true;
        }
        return false;
    }

    private SearchOutcome executePipeline(String cacheKey, String normalizedAddress) {
        // 2 & 3. Check MySQL cache; return hit without spending credits
        Optional<LocationCache> cached = locationCacheService.findValidEntry(cacheKey);
        if (cached.isPresent()) {
            creditGuard.recordCacheHit();
            LocationCache entry = cached.get();
            return new SearchOutcome(
                    SearchStatus.FOUND,
                    LocationSearchResponse.ok(locationCacheService.extractSuggestions(entry)));
        }

        if (!properties.hasApiKey()) {
            creditGuard.recordConfigurationFailure();
            log.warn("Geocoding cache MISS [key={}] rejected: Geoapify API key missing",
                    LocationCacheService.shortKey(cacheKey));
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail("Geoapify API key is not configured."));
        }

        // 4 & 5. Check CreditGuard and reserve estimated credit atomically
        CreditGuard.ReservationDecision reservation = creditGuard.tryReserveCredit(GeoapifyOperation.GEOCODE);
        if (!reservation.allowed()) {
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail(
                            "Daily Geoapify credit budget exhausted. External lookup blocked to preserve emergency reserve."));
        }

        // 6. Call Geoapify
        log.info("Geocoding cache MISS [key={}]; calling Geoapify API", LocationCacheService.shortKey(cacheKey));
        GeoapifyClient.GeocodeClientResult result;
        try {
            result = geoapifyClient.geocodeAddress(normalizedAddress);
        } catch (RuntimeException ex) {
            creditGuard.recordExternalFailure(GeoapifyOperation.GEOCODE);
            throw ex;
        }

        // 9. Handle HTTP/timeout/network failure without caching
        if (!result.requestSucceeded()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.GEOCODE);
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail(result.errorMessage() != null
                            ? result.errorMessage()
                            : "Location lookup failed."));
        }

        // Empty or incomplete result -> never cache unsuccessful responses; account failure vs empty cleanly
        List<GeoapifyGeocodeResponse.Feature> rawFeatures = result.features();
        if ((rawFeatures == null || rawFeatures.isEmpty()) && result.firstFeature().isPresent()) {
            rawFeatures = List.of(result.firstFeature().get());
        }
        if (rawFeatures == null || rawFeatures.isEmpty()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.GEOCODE);
            return new SearchOutcome(
                    SearchStatus.NOT_FOUND,
                    LocationSearchResponse.fail("No matching location was found for the given address."));
        }

        Map<String, LocationSearchResponse.Suggestion> deduplicated = new LinkedHashMap<>();
        for (GeoapifyGeocodeResponse.Feature feature : rawFeatures) {
            BigDecimal lat = feature.resolveLatitude();
            BigDecimal lon = feature.resolveLongitude();
            if (lat == null || lon == null) {
                continue;
            }
            String formatted = feature.resolveFormattedAddress();
            String resolvedAddress = (formatted != null && !formatted.isBlank()) ? formatted.trim() : normalizedAddress;
            String dedupKey = resolvedAddress.toLowerCase() + "|" + lat.toPlainString() + "|" + lon.toPlainString();
            deduplicated.putIfAbsent(dedupKey, new LocationSearchResponse.Suggestion(resolvedAddress, lat, lon));
        }

        if (deduplicated.isEmpty()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.GEOCODE);
            return new SearchOutcome(
                    SearchStatus.NOT_FOUND,
                    LocationSearchResponse.fail("Location result did not include coordinates."));
        }

        List<LocationSearchResponse.Suggestion> suggestions = new ArrayList<>(deduplicated.values());
        locationCacheService.saveSuccessfulResult(
                cacheKey, normalizedAddress, suggestions, LocationCacheService.DEFAULT_PROVIDER);
        creditGuard.recordExternalSuccess(GeoapifyOperation.GEOCODE);

        return new SearchOutcome(
                SearchStatus.FOUND,
                LocationSearchResponse.ok(suggestions));
    }

    private SearchOutcome awaitInFlight(CompletableFuture<SearchOutcome> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail("Location lookup was interrupted."));
        } catch (ExecutionException ex) {
            return new SearchOutcome(
                    SearchStatus.UNAVAILABLE,
                    LocationSearchResponse.fail("Unable to complete location lookup."));
        }
    }

    private static boolean containsControlCharacters(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
