package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.GeoapifyPlacesResponse;
import com.carejourney.dto.NearbyStayDto;
import com.carejourney.dto.NearbyStaysResponse;
import com.carejourney.entity.Hospital;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

/**
 * Discovers nearby accommodation around a published hospital's saved public
 * coordinates using {@link GeoapifyClient} Places API v2, reusing
 * {@link LocationCacheService} and {@link CreditGuard}.
 *
 * <p>Only hospital coordinates, search radius, and limit are sent externally;
 * patient data is never collected or transmitted, and unverified fields (prices,
 * ratings, phone numbers, fake links) are never invented.
 */
@Service
public class GeoapifyPlacesService {

    public static final List<Integer> SUPPORTED_RADII_KM = List.of(2, 5, 10, 25);
    private static final Logger log = LoggerFactory.getLogger(GeoapifyPlacesService.class);
    private static final int MIN_RADIUS_KM = 1;
    private static final int MAX_RADIUS_KM = 25;
    private static final int MAX_LIMIT = 20;

    private final GeoapifyClient geoapifyClient;
    private final GeoapifyProperties properties;
    private final LocationCacheService locationCacheService;
    private final CreditGuard creditGuard;
    private final ConcurrentHashMap<String, CompletableFuture<NearbyStaysResponse>> inFlightSearches =
            new ConcurrentHashMap<>();

    public GeoapifyPlacesService(
            GeoapifyClient geoapifyClient,
            GeoapifyProperties properties,
            LocationCacheService locationCacheService,
            CreditGuard creditGuard) {
        this.geoapifyClient = geoapifyClient;
        this.properties = properties;
        this.locationCacheService = locationCacheService;
        this.creditGuard = creditGuard;
    }

    public NearbyStaysResponse findNearbyStays(Hospital hospital, Integer requestedRadiusKm) {
        if (hospital == null) {
            return new NearbyStaysResponse("", "", false, null, null, 5, SUPPORTED_RADII_KM, false, false, List.of(),
                    "Hospital not found.");
        }

        int radiusKm = normalizeRadiusKm(requestedRadiusKm);
        int limit = Math.min(MAX_LIMIT, Math.max(1, properties.getPlaces().getMaxResults()));

        if (hospital.getLatitude() == null || hospital.getLongitude() == null) {
            return new NearbyStaysResponse(
                    hospital.getSlug(),
                    hospital.getName(),
                    false,
                    null,
                    null,
                    radiusKm,
                    SUPPORTED_RADII_KM,
                    false,
                    false,
                    List.of(),
                    "Location coordinates are not yet available for nearby accommodation search.");
        }

        if (!properties.isEnabled() || !properties.getPlaces().isEnabled()) {
            return new NearbyStaysResponse(
                    hospital.getSlug(),
                    hospital.getName(),
                    true,
                    hospital.getLatitude(),
                    hospital.getLongitude(),
                    radiusKm,
                    SUPPORTED_RADII_KM,
                    false,
                    false,
                    List.of(),
                    "Live nearby accommodation search is currently disabled.");
        }

        BigDecimal lat = hospital.getLatitude();
        BigDecimal lon = hospital.getLongitude();
        String cacheKey = LocationCacheService.buildPlacesCacheKey(lat, lon, radiusKm, limit);
        String querySummary = LocationCacheService.buildPlacesQuerySummary(lat, lon, radiusKm, limit);

        CompletableFuture<NearbyStaysResponse> createdFuture = new CompletableFuture<>();
        CompletableFuture<NearbyStaysResponse> existingFuture = inFlightSearches.putIfAbsent(cacheKey, createdFuture);
        if (existingFuture != null) {
            NearbyStaysResponse shared = awaitInFlight(hospital, radiusKm, existingFuture);
            if (shared.available()) {
                creditGuard.recordCacheHit();
            }
            return adaptHospitalIdentity(hospital, shared);
        }

        try {
            NearbyStaysResponse outcome = executePipeline(hospital, lat, lon, radiusKm, limit, cacheKey, querySummary);
            createdFuture.complete(outcome);
            return outcome;
        } catch (RuntimeException ex) {
            log.warn("Unexpected nearby-stays failure [key={}]: {}",
                    LocationCacheService.shortKey(cacheKey), ex.getMessage());
            NearbyStaysResponse fallback = unavailableResponse(hospital, radiusKm, "Unable to load nearby accommodation right now.");
            createdFuture.complete(fallback);
            return fallback;
        } finally {
            inFlightSearches.remove(cacheKey, createdFuture);
        }
    }

    private NearbyStaysResponse executePipeline(
            Hospital hospital,
            BigDecimal lat,
            BigDecimal lon,
            int radiusKm,
            int limit,
            String cacheKey,
            String querySummary) {

        Optional<List<NearbyStayDto>> cached = locationCacheService.findValidPlacesEntry(cacheKey);
        if (cached.isPresent()) {
            creditGuard.recordCacheHit();
            return new NearbyStaysResponse(
                    hospital.getSlug(),
                    hospital.getName(),
                    true,
                    lat,
                    lon,
                    radiusKm,
                    SUPPORTED_RADII_KM,
                    true,
                    true,
                    cached.get(),
                    null);
        }

        if (!properties.hasApiKey()) {
            creditGuard.recordConfigurationFailure();
            log.warn("Places cache MISS [key={}] rejected: Geoapify API key missing",
                    LocationCacheService.shortKey(cacheKey));
            return unavailableResponse(hospital, radiusKm, "Geoapify API key is not configured.");
        }

        CreditGuard.ReservationDecision reservation = creditGuard.tryReserveCredit(GeoapifyOperation.PLACES);
        if (!reservation.allowed()) {
            return unavailableResponse(
                    hospital,
                    radiusKm,
                    "Daily location lookup limit reached. Nearby accommodation search is temporarily paused.");
        }

        log.info("Places cache MISS [key={}]; calling Geoapify Places API (radius={}km, limit={})",
                LocationCacheService.shortKey(cacheKey), radiusKm, limit);

        GeoapifyClient.PlacesClientResult clientResult;
        try {
            clientResult = geoapifyClient.searchNearbyAccommodation(lat, lon, radiusKm * 1000, limit);
        } catch (RuntimeException ex) {
            creditGuard.recordExternalFailure(GeoapifyOperation.PLACES);
            throw ex;
        }

        if (!clientResult.requestSucceeded()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.PLACES);
            return unavailableResponse(
                    hospital,
                    radiusKm,
                    clientResult.errorMessage() != null ? clientResult.errorMessage() : "Nearby accommodation lookup failed.");
        }

        List<NearbyStayDto> mapped = mapFeatures(clientResult.features(), lat.doubleValue(), lon.doubleValue());
        creditGuard.recordExternalSuccess(GeoapifyOperation.PLACES);

        if (!mapped.isEmpty()) {
            locationCacheService.savePlacesResult(cacheKey, querySummary, mapped);
        }

        return new NearbyStaysResponse(
                hospital.getSlug(),
                hospital.getName(),
                true,
                lat,
                lon,
                radiusKm,
                SUPPORTED_RADII_KM,
                true,
                false,
                mapped,
                mapped.isEmpty() ? "No accommodation found within " + radiusKm + " km." : null);
    }

    private static List<NearbyStayDto> mapFeatures(
            List<GeoapifyPlacesResponse.Feature> features,
            double hospitalLat,
            double hospitalLon) {
        if (features == null || features.isEmpty()) {
            return List.of();
        }
        List<NearbyStayDto> stays = new ArrayList<>();
        for (GeoapifyPlacesResponse.Feature feature : features) {
            if (feature == null || feature.properties() == null) {
                continue;
            }
            BigDecimal stayLat = feature.resolveLatitude();
            BigDecimal stayLon = feature.resolveLongitude();
            if (stayLat == null || stayLon == null) {
                continue;
            }

            GeoapifyPlacesResponse.Properties props = feature.properties();
            String name = firstNonBlank(props.name(), props.addressLine1(), "Accommodation");
            String categoryCode = resolveCategoryCode(props.categories());
            String address = resolveAddress(props, name);

            double distKm = (props.distance() != null && props.distance() >= 0)
                    ? roundTwoDecimals(props.distance() / 1000.0)
                    : roundTwoDecimals(haversineKm(hospitalLat, hospitalLon, stayLat.doubleValue(), stayLon.doubleValue()));

            String websiteUrl = sanitizeHttpUrl(extractWebsite(props));

            stays.add(new NearbyStayDto(
                    name,
                    categoryCode,
                    address,
                    distKm,
                    stayLat,
                    stayLon,
                    websiteUrl
            ));
        }
        stays.sort(Comparator.comparingDouble(NearbyStayDto::distanceKm));
        return stays;
    }

    private static String extractWebsite(GeoapifyPlacesResponse.Properties props) {
        if (props.website() != null && !props.website().isBlank()) {
            return props.website();
        }
        if (props.datasource() != null && props.datasource().get("raw") instanceof java.util.Map<?, ?> raw) {
            Object rawSite = raw.get("website");
            if (rawSite == null) {
                rawSite = raw.get("contact:website");
            }
            if (rawSite != null) {
                return String.valueOf(rawSite);
            }
        }
        return null;
    }

    private static String sanitizeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String candidate = rawUrl.trim();
        try {
            URI uri = URI.create(candidate);
            String scheme = uri.getScheme();
            if (scheme != null && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && !uri.getHost().isBlank()) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private static String resolveCategoryCode(List<String> categories) {
        if (categories == null || categories.isEmpty()) {
            return "ACCOMMODATION";
        }
        for (String cat : categories) {
            if (cat == null) continue;
            String lower = cat.toLowerCase(Locale.ROOT);
            if (lower.contains("apartment")) return "SERVICED_APARTMENT";
            if (lower.contains("guest_house") || lower.contains("hostel")) return "GUEST_HOUSE";
            if (lower.contains("hotel") || lower.contains("motel")) return "HOTEL";
        }
        return "ACCOMMODATION";
    }

    private static String resolveAddress(GeoapifyPlacesResponse.Properties props, String fallbackName) {
        String formatted = props.formatted();
        if (formatted != null && !formatted.isBlank()) {
            return formatted.trim();
        }
        String l1 = props.addressLine1() != null ? props.addressLine1().trim() : "";
        String l2 = props.addressLine2() != null ? props.addressLine2().trim() : "";
        if (!l1.isEmpty() && !l2.isEmpty() && !l1.equalsIgnoreCase(fallbackName)) {
            return l1 + ", " + l2;
        }
        if (!l2.isEmpty()) {
            return l2;
        }
        return !l1.isEmpty() ? l1 : null;
    }

    private static String firstNonBlank(String... values) {
        for (String val : values) {
            if (val != null && !val.isBlank()) {
                return val.trim();
            }
        }
        return "Accommodation";
    }

    private int normalizeRadiusKm(Integer requested) {
        int raw = requested != null ? requested : properties.getPlaces().getDefaultRadiusKm();
        return Math.max(MIN_RADIUS_KM, Math.min(MAX_RADIUS_KM, raw));
    }

    private static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static NearbyStaysResponse unavailableResponse(Hospital hospital, int radiusKm, String message) {
        return new NearbyStaysResponse(
                hospital.getSlug(),
                hospital.getName(),
                true,
                hospital.getLatitude(),
                hospital.getLongitude(),
                radiusKm,
                SUPPORTED_RADII_KM,
                false,
                false,
                List.of(),
                message);
    }

    private static NearbyStaysResponse adaptHospitalIdentity(Hospital hospital, NearbyStaysResponse shared) {
        return new NearbyStaysResponse(
                hospital.getSlug(),
                hospital.getName(),
                shared.hasCoordinates(),
                shared.hospitalLatitude(),
                shared.hospitalLongitude(),
                shared.radiusKm(),
                shared.radiusOptions(),
                shared.available(),
                true,
                shared.stays(),
                shared.message());
    }

    private NearbyStaysResponse awaitInFlight(
            Hospital hospital,
            int radiusKm,
            CompletableFuture<NearbyStaysResponse> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return unavailableResponse(hospital, radiusKm, "Nearby accommodation lookup was interrupted.");
        } catch (ExecutionException ex) {
            return unavailableResponse(hospital, radiusKm, "Unable to complete nearby accommodation lookup.");
        }
    }
}
