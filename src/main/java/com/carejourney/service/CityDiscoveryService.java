package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.*;
import com.carejourney.entity.City;
import com.carejourney.repository.CityRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

/**
 * Shared backend city autocomplete (Geoapify Geocoding + known Indian medical hubs)
 * and live external hospital discovery using Geoapify Places API ({@code healthcare.hospital}),
 * reusing {@link LocationCacheService} and {@link CreditGuard} without exposing secrets or PII.
 */
@Service
public class CityDiscoveryService {

    public static final String SOURCE_EXTERNAL_GEOAPIFY = "EXTERNAL_GEOAPIFY";
    public static final String EXTERNAL_DISCLAIMER =
            "External Place Data is retrieved from Geoapify and is not automatically verified by CareJourney. Pricing, accreditations, and clinical availability are not confirmed.";

    private static final Logger log = LoggerFactory.getLogger(CityDiscoveryService.class);
    private static final int DEFAULT_HOSPITAL_RADIUS_KM = 15;

    private record SeedCityHub(String name, String state, String slug, double lat, double lon, double span) {}

    private static final List<SeedCityHub> INDIAN_HUBS = List.of(
            new SeedCityHub("Delhi", "Delhi", "delhi", 28.6139, 77.2090, 0.22),
            new SeedCityHub("New Delhi", "Delhi", "delhi", 28.6139, 77.2090, 0.18),
            new SeedCityHub("Lucknow", "Uttar Pradesh", "lucknow", 26.8467, 80.9462, 0.14),
            new SeedCityHub("Mumbai", "Maharashtra", "mumbai", 19.0760, 72.8777, 0.20),
            new SeedCityHub("Chennai", "Tamil Nadu", "chennai", 13.0827, 80.2707, 0.16),
            new SeedCityHub("Bengaluru", "Karnataka", "bangalore", 12.9716, 77.5946, 0.18),
            new SeedCityHub("Bangalore", "Karnataka", "bangalore", 12.9716, 77.5946, 0.18),
            new SeedCityHub("Hyderabad", "Telangana", "hyderabad", 17.3850, 78.4867, 0.18),
            new SeedCityHub("Jaipur", "Rajasthan", "jaipur", 26.9124, 75.7873, 0.15),
            new SeedCityHub("Varanasi", "Uttar Pradesh", "varanasi", 25.3176, 82.9739, 0.12),
            new SeedCityHub("Agra", "Uttar Pradesh", "agra", 27.1767, 78.0081, 0.12),
            new SeedCityHub("Kochi", "Kerala", "kochi", 9.9312, 76.2673, 0.14),
            new SeedCityHub("Pune", "Maharashtra", "pune", 18.5204, 73.8567, 0.16),
            new SeedCityHub("Kolkata", "West Bengal", "kolkata", 22.5726, 88.3639, 0.18),
            new SeedCityHub("Ahmedabad", "Gujarat", "ahmedabad", 23.0225, 72.5714, 0.15)
    );

    public record HospitalSearchOutcome(
            boolean available,
            boolean cached,
            boolean quotaExceeded,
            List<DiscoveredHospitalDto> hospitals,
            String errorMessage
    ) {}

    private final GeoapifyClient geoapifyClient;
    private final GeoapifyProperties properties;
    private final LocationCacheService locationCacheService;
    private final CreditGuard creditGuard;
    private final CityRepository cityRepository;
    private final ConcurrentHashMap<String, CompletableFuture<HospitalSearchOutcome>> inFlightDiscoveries =
            new ConcurrentHashMap<>();

    public CityDiscoveryService(
            GeoapifyClient geoapifyClient,
            GeoapifyProperties properties,
            LocationCacheService locationCacheService,
            CreditGuard creditGuard,
            CityRepository cityRepository) {
        this.geoapifyClient = geoapifyClient;
        this.properties = properties;
        this.locationCacheService = locationCacheService;
        this.creditGuard = creditGuard;
        this.cityRepository = cityRepository;
    }

    public List<CitySuggestionDto> autocompleteCities(String rawQuery) {
        String normalized = LocationCacheService.normalizeQuery(rawQuery);
        if (normalized == null || normalized.length() < 2) {
            return List.of();
        }

        Map<String, CitySuggestionDto> merged = new LinkedHashMap<>();
        String qLower = normalized.toLowerCase(Locale.ROOT);

        // Include matching Indian hubs / DB cities cleanly
        Map<String, String> dbSlugsByName = new HashMap<>();
        for (City c : cityRepository.findAllByOrderByNameAsc()) {
            dbSlugsByName.put(c.getName().toLowerCase(Locale.ROOT), c.getSlug());
        }

        for (SeedCityHub hub : INDIAN_HUBS) {
            if (hub.name().toLowerCase(Locale.ROOT).contains(qLower)
                    || hub.state().toLowerCase(Locale.ROOT).contains(qLower)) {
                String dbSlug = dbSlugsByName.getOrDefault(hub.name().toLowerCase(Locale.ROOT), hub.slug());
                String dedupKey = hub.name().toLowerCase(Locale.ROOT) + "|" + hub.state().toLowerCase(Locale.ROOT);
                merged.putIfAbsent(dedupKey, new CitySuggestionDto(
                        hub.name(),
                        hub.name() + ", " + hub.state() + ", India",
                        hub.state(),
                        "India",
                        BigDecimal.valueOf(hub.lat()).setScale(7, RoundingMode.HALF_UP),
                        BigDecimal.valueOf(hub.lon()).setScale(7, RoundingMode.HALF_UP),
                        BigDecimal.valueOf(hub.lat() - hub.span()).setScale(7, RoundingMode.HALF_UP),
                        BigDecimal.valueOf(hub.lat() + hub.span()).setScale(7, RoundingMode.HALF_UP),
                        BigDecimal.valueOf(hub.lon() - hub.span()).setScale(7, RoundingMode.HALF_UP),
                        BigDecimal.valueOf(hub.lon() + hub.span()).setScale(7, RoundingMode.HALF_UP),
                        dbSlug,
                        "CAREJOURNEY_HUB"
                ));
            }
        }

        // Enrich with Geoapify Geocoding autocomplete when enabled and key present
        if (properties.isEnabled() && properties.hasApiKey() && normalized.length() >= 3) {
            String cacheKey = LocationCacheService.buildCityAutocompleteCacheKey(normalized);
            Optional<List<CitySuggestionDto>> cached = locationCacheService.findValidCitySuggestions(cacheKey);
            if (cached.isPresent()) {
                creditGuard.recordCacheHit();
                for (CitySuggestionDto dto : cached.get()) {
                    String k = dto.name().toLowerCase(Locale.ROOT) + "|" + (dto.state() != null ? dto.state().toLowerCase(Locale.ROOT) : "");
                    merged.putIfAbsent(k, dto);
                }
            } else {
                CreditGuard.ReservationDecision decision = creditGuard.tryReserveCredit(GeoapifyOperation.GEOCODE);
                if (decision.allowed()) {
                    GeoapifyClient.GeocodeClientResult result = geoapifyClient.cityAutocomplete(normalized);
                    if (result.requestSucceeded()) {
                        creditGuard.recordExternalSuccess(GeoapifyOperation.GEOCODE);
                        List<CitySuggestionDto> remote = mapAutocompleteFeatures(result.features(), dbSlugsByName);
                        if (!remote.isEmpty()) {
                            locationCacheService.saveCitySuggestions(cacheKey, "city-ac:" + normalized, remote);
                            for (CitySuggestionDto dto : remote) {
                                String k = dto.name().toLowerCase(Locale.ROOT) + "|" + (dto.state() != null ? dto.state().toLowerCase(Locale.ROOT) : "");
                                merged.putIfAbsent(k, dto);
                            }
                        }
                    } else {
                        creditGuard.recordExternalFailure(GeoapifyOperation.GEOCODE);
                    }
                }
            }
        }

        return merged.values().stream().limit(8).toList();
    }

    public HospitalSearchOutcome discoverHospitalsNearCity(
            BigDecimal cityLat,
            BigDecimal cityLon,
            String cityName,
            Integer requestedRadiusKm) {

        if (cityLat == null || cityLon == null
                || !AdminMapHospitalDto.isValidCoordinatePair(cityLat, cityLon)) {
            return new HospitalSearchOutcome(false, false, false, List.of(), "Valid city coordinates are required.");
        }

        int radiusKm = requestedRadiusKm != null ? Math.max(2, Math.min(35, requestedRadiusKm)) : DEFAULT_HOSPITAL_RADIUS_KM;
        int limit = Math.min(20, Math.max(5, properties.getPlaces().getMaxResults()));

        String cacheKey = LocationCacheService.buildHospitalDiscoveryCacheKey(cityLat, cityLon, radiusKm, limit);
        String summary = LocationCacheService.buildHospitalDiscoveryQuerySummary(cityLat, cityLon, radiusKm, limit);

        CompletableFuture<HospitalSearchOutcome> created = new CompletableFuture<>();
        CompletableFuture<HospitalSearchOutcome> existing = inFlightDiscoveries.putIfAbsent(cacheKey, created);
        if (existing != null) {
            HospitalSearchOutcome shared = awaitInFlight(existing);
            if (shared.available()) {
                creditGuard.recordCacheHit();
            }
            return new HospitalSearchOutcome(shared.available(), true, shared.quotaExceeded(), shared.hospitals(), shared.errorMessage());
        }

        try {
            HospitalSearchOutcome outcome = executeHospitalDiscovery(cityLat, cityLon, cityName, radiusKm, limit, cacheKey, summary);
            created.complete(outcome);
            return outcome;
        } catch (RuntimeException ex) {
            log.warn("Unexpected hospital discovery error [key={}]: {}", LocationCacheService.shortKey(cacheKey), ex.getMessage());
            HospitalSearchOutcome fallback = new HospitalSearchOutcome(false, false, false, List.of(), "Unable to load discovered hospitals right now.");
            created.complete(fallback);
            return fallback;
        } finally {
            inFlightDiscoveries.remove(cacheKey, created);
        }
    }

    private HospitalSearchOutcome executeHospitalDiscovery(
            BigDecimal cityLat,
            BigDecimal cityLon,
            String cityName,
            int radiusKm,
            int limit,
            String cacheKey,
            String summary) {

        Optional<List<DiscoveredHospitalDto>> cached = locationCacheService.findValidHospitalDiscoveryEntry(cacheKey);
        if (cached.isPresent()) {
            creditGuard.recordCacheHit();
            return new HospitalSearchOutcome(true, true, false, cached.get(), null);
        }

        if (!properties.isEnabled() || !properties.getPlaces().isEnabled()) {
            return new HospitalSearchOutcome(false, false, false, List.of(), "Live external hospital discovery is disabled.");
        }
        if (!properties.hasApiKey()) {
            return new HospitalSearchOutcome(false, false, false, List.of(), "Geoapify API key is not configured.");
        }

        int placesCost = properties.getCreditCostForPlaces(limit);
        CreditGuard.ReservationDecision decision = creditGuard.tryReserveCredit(GeoapifyOperation.PLACES, placesCost);
        if (!decision.allowed()) {
            return new HospitalSearchOutcome(
                    false, false, true, List.of(),
                    "Daily Geoapify lookup budget reached. External hospital discovery is paused to protect emergency reserve.");
        }

        GeoapifyClient.PlacesClientResult result = geoapifyClient.searchHospitalsNearCity(
                cityLat, cityLon, radiusKm * 1000, limit);

        if (!result.requestSucceeded()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.PLACES);
            return new HospitalSearchOutcome(
                    false, false, false, List.of(),
                    result.errorMessage() != null ? result.errorMessage() : "External hospital discovery failed.");
        }

        List<DiscoveredHospitalDto> mapped = mapDiscoveredHospitals(
                result.features(), cityLat.doubleValue(), cityLon.doubleValue(), cityName);
        creditGuard.recordExternalSuccess(GeoapifyOperation.PLACES);
        if (!mapped.isEmpty()) {
            locationCacheService.saveHospitalDiscoveryResult(cacheKey, summary, mapped);
        }
        return new HospitalSearchOutcome(true, false, false, mapped, null);
    }

    private List<CitySuggestionDto> mapAutocompleteFeatures(
            List<GeoapifyGeocodeResponse.Feature> features,
            Map<String, String> dbSlugsByName) {
        if (features == null || features.isEmpty()) {
            return List.of();
        }
        List<CitySuggestionDto> out = new ArrayList<>();
        for (GeoapifyGeocodeResponse.Feature f : features) {
            BigDecimal lat = f.resolveLatitude();
            BigDecimal lon = f.resolveLongitude();
            if (lat == null || lon == null || !AdminMapHospitalDto.isValidCoordinatePair(lat, lon)) {
                continue;
            }
            var p = f.properties();
            String city = p != null && p.city() != null && !p.city().isBlank()
                    ? p.city().trim()
                    : (p != null && p.formatted() != null ? p.formatted().split(",")[0].trim() : null);
            if (city == null || city.isBlank()) {
                continue;
            }
            BigDecimal minLon = null, minLat = null, maxLon = null, maxLat = null;
            if (f.bbox() != null && f.bbox().size() == 4) {
                minLon = f.bbox().get(0);
                minLat = f.bbox().get(1);
                maxLon = f.bbox().get(2);
                maxLat = f.bbox().get(3);
            }
            String dbSlug = dbSlugsByName.get(city.toLowerCase(Locale.ROOT));
            if (dbSlug == null && "bengaluru".equalsIgnoreCase(city)) {
                dbSlug = dbSlugsByName.get("bangalore");
            }
            out.add(new CitySuggestionDto(
                    city,
                    p != null && p.formatted() != null ? p.formatted() : city,
                    p != null ? p.state() : null,
                    p != null && p.country() != null ? p.country() : "India",
                    lat, lon, minLat, maxLat, minLon, maxLon, dbSlug, "GEOAPIFY"
            ));
        }
        return out;
    }

    private static List<DiscoveredHospitalDto> mapDiscoveredHospitals(
            List<GeoapifyPlacesResponse.Feature> features,
            double centerLat,
            double centerLon,
            String fallbackCityName) {
        if (features == null || features.isEmpty()) {
            return List.of();
        }
        Map<String, DiscoveredHospitalDto> deduplicated = new LinkedHashMap<>();
        for (GeoapifyPlacesResponse.Feature f : features) {
            if (f == null || f.properties() == null) {
                continue;
            }
            BigDecimal lat = f.resolveLatitude();
            BigDecimal lon = f.resolveLongitude();
            if (lat == null || lon == null || !AdminMapHospitalDto.isValidCoordinatePair(lat, lon)) {
                continue;
            }
            GeoapifyPlacesResponse.Properties props = f.properties();
            String name = firstNonBlank(props.name(), props.addressLine1(), null);
            if (name == null) {
                continue;
            }
            String address = firstNonBlank(props.formatted(), combineLines(props.addressLine1(), props.addressLine2()), null);
            String cityName = firstNonBlank(props.city(), props.state(), fallbackCityName);
            String phone = extractPhone(props);
            String website = sanitizeHttpUrl(extractWebsite(props));
            double distKm = (props.distance() != null && props.distance() >= 0)
                    ? Math.round((props.distance() / 1000.0) * 100.0) / 100.0
                    : Math.round(GeoapifyPlacesService.haversineKm(centerLat, centerLon, lat.doubleValue(), lon.doubleValue()) * 100.0) / 100.0;
            String placeId = (props.placeId() != null && !props.placeId().isBlank())
                    ? props.placeId().trim()
                    : name.toLowerCase(Locale.ROOT) + "|" + lat.setScale(4, RoundingMode.HALF_UP) + "|" + lon.setScale(4, RoundingMode.HALF_UP);

            String dedupKey = name.toLowerCase(Locale.ROOT) + "|" + lat.setScale(4, RoundingMode.HALF_UP) + "|" + lon.setScale(4, RoundingMode.HALF_UP);
            deduplicated.putIfAbsent(dedupKey, new DiscoveredHospitalDto(
                    placeId,
                    name,
                    address,
                    cityName,
                    "Hospital",
                    lat,
                    lon,
                    distKm,
                    phone,
                    website,
                    false,
                    SOURCE_EXTERNAL_GEOAPIFY,
                    "External Place Data · Not Verified by CareJourney"
            ));
        }
        return deduplicated.values().stream()
                .sorted(Comparator.comparingDouble(d -> d.distanceKm() != null ? d.distanceKm() : Double.MAX_VALUE))
                .toList();
    }

    private static String extractPhone(GeoapifyPlacesResponse.Properties props) {
        if (props.contact() != null && props.contact().get("phone") != null) {
            String v = String.valueOf(props.contact().get("phone")).trim();
            if (!v.isEmpty()) return v;
        }
        if (props.datasource() != null && props.datasource().get("raw") instanceof Map<?, ?> raw) {
            for (String key : List.of("phone", "contact:phone", "mobile")) {
                Object val = raw.get(key);
                if (val != null && !String.valueOf(val).isBlank()) {
                    return String.valueOf(val).trim();
                }
            }
        }
        return null;
    }

    private static String extractWebsite(GeoapifyPlacesResponse.Properties props) {
        if (props.website() != null && !props.website().isBlank()) {
            return props.website();
        }
        if (props.datasource() != null && props.datasource().get("raw") instanceof Map<?, ?> raw) {
            for (String key : List.of("website", "contact:website")) {
                Object val = raw.get(key);
                if (val != null && !String.valueOf(val).isBlank()) {
                    return String.valueOf(val);
                }
            }
        }
        return null;
    }

    private static String sanitizeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        try {
            URI uri = URI.create(rawUrl.trim());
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

    private static String combineLines(String l1, String l2) {
        String a = l1 != null ? l1.trim() : "";
        String b = l2 != null ? l2.trim() : "";
        if (!a.isEmpty() && !b.isEmpty()) return a + ", " + b;
        return !a.isEmpty() ? a : (!b.isEmpty() ? b : null);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }

    private HospitalSearchOutcome awaitInFlight(CompletableFuture<HospitalSearchOutcome> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new HospitalSearchOutcome(false, false, false, List.of(), "Hospital lookup was interrupted.");
        } catch (ExecutionException ex) {
            return new HospitalSearchOutcome(false, false, false, List.of(), "Unable to complete hospital lookup.");
        }
    }
}
