package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.CitySuggestionDto;
import com.carejourney.dto.DiscoveredHospitalDto;
import com.carejourney.dto.ExploreRouteDto;
import com.carejourney.dto.LocationSearchResponse;
import com.carejourney.dto.NearbyStayDto;
import com.carejourney.entity.LocationCache;
import com.carejourney.entity.PlacesCache;
import com.carejourney.repository.LocationCacheRepository;
import com.carejourney.repository.PlacesCacheRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Unified MySQL-persisted cache manager for both Geoapify Geocoding results
 * ({@link LocationCache}) and Geoapify Places nearby-stay results ({@link PlacesCache}),
 * sharing SHA-256 key generation, TTL checks, and concurrency-safe upserts.
 */
@Service
public class LocationCacheService {

    public static final String DEFAULT_PROVIDER = "GEOAPIFY";
    private static final Logger log = LoggerFactory.getLogger(LocationCacheService.class);

    private final LocationCacheRepository repository;
    private final PlacesCacheRepository placesRepository;
    private final GeoapifyProperties properties;
    private final TransactionTemplate requiresNewTx;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Object writeLock = new Object();

    @Autowired
    public LocationCacheService(
            LocationCacheRepository repository,
            PlacesCacheRepository placesRepository,
            GeoapifyProperties properties,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper) {
        this(repository, placesRepository, properties, transactionManager, objectMapper, Clock.systemDefaultZone());
    }

    public LocationCacheService(
            LocationCacheRepository repository,
            GeoapifyProperties properties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this(repository, null, properties, transactionManager, new ObjectMapper(), clock);
    }

    public LocationCacheService(
            LocationCacheRepository repository,
            PlacesCacheRepository placesRepository,
            GeoapifyProperties properties,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            Clock clock) {
        this.repository = repository;
        this.placesRepository = placesRepository;
        this.properties = properties;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public static String normalizeQuery(String rawAddress) {
        if (rawAddress == null) {
            return null;
        }
        String collapsed = rawAddress.trim()
                .replaceAll("\\s+", " ")
                .replaceAll("\\s*,\\s*", ", ")
                .replaceAll("(,\\s*)+", ", ")
                .replaceAll("^,\\s*|\\s*,$", "")
                .trim();
        return collapsed.isEmpty() ? null : collapsed;
    }

    public static String buildCacheKey(String normalizedQuery) {
        return sha256Hex(normalizedQuery.toLowerCase(Locale.ROOT));
    }

    public static String buildPlacesQuerySummary(BigDecimal lat, BigDecimal lon, int radiusKm, int maxResults) {
        String rLat = lat.setScale(4, RoundingMode.HALF_UP).toPlainString();
        String rLon = lon.setScale(4, RoundingMode.HALF_UP).toPlainString();
        return "places:" + rLat + "," + rLon + ":r=" + radiusKm + "km:limit=" + maxResults;
    }

    public static String buildPlacesCacheKey(BigDecimal lat, BigDecimal lon, int radiusKm, int maxResults) {
        return sha256Hex(buildPlacesQuerySummary(lat, lon, radiusKm, maxResults));
    }

    public static String buildRouteQuerySummary(BigDecimal fromLat, BigDecimal fromLon, BigDecimal toLat, BigDecimal toLon) {
        return "route:"
                + fromLat.setScale(4, RoundingMode.HALF_UP).toPlainString() + ","
                + fromLon.setScale(4, RoundingMode.HALF_UP).toPlainString() + "->"
                + toLat.setScale(4, RoundingMode.HALF_UP).toPlainString() + ","
                + toLon.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    public static String buildRouteCacheKey(BigDecimal fromLat, BigDecimal fromLon, BigDecimal toLat, BigDecimal toLon) {
        return sha256Hex(buildRouteQuerySummary(fromLat, fromLon, toLat, toLon));
    }

    public static String buildHospitalDiscoveryQuerySummary(BigDecimal lat, BigDecimal lon, int radiusKm, int maxResults) {
        String rLat = lat.setScale(3, RoundingMode.HALF_UP).toPlainString();
        String rLon = lon.setScale(3, RoundingMode.HALF_UP).toPlainString();
        return "hosp-places:" + rLat + "," + rLon + ":r=" + radiusKm + "km:limit=" + maxResults;
    }

    public static String buildHospitalDiscoveryCacheKey(BigDecimal lat, BigDecimal lon, int radiusKm, int maxResults) {
        return sha256Hex(buildHospitalDiscoveryQuerySummary(lat, lon, radiusKm, maxResults));
    }

    public static String buildCityAutocompleteCacheKey(String normalizedQuery) {
        return sha256Hex("city-ac:" + normalizedQuery.toLowerCase(Locale.ROOT));
    }

    public static String shortKey(String cacheKey) {
        return cacheKey != null && cacheKey.length() >= 8 ? cacheKey.substring(0, 8) : String.valueOf(cacheKey);
    }

    public Optional<LocationCache> findValidEntry(String cacheKey) {
        if (!isGeocodeCacheActive()) {
            return Optional.empty();
        }
        LocalDateTime now = currentTimeInUsageZone();
        synchronized (writeLock) {
            return requiresNewTx.execute(status -> {
                Optional<LocationCache> existing = repository.findByCacheKey(cacheKey);
                if (existing.isEmpty()) {
                    return Optional.empty();
                }
                LocationCache entry = existing.get();
                if (entry.isExpiredAt(now)) {
                    log.debug("Geocoding cache EXPIRED [key={}]", shortKey(cacheKey));
                    return Optional.empty();
                }
                entry.setHitCount(entry.getHitCount() + 1);
                entry.setLastAccessedAt(now);
                LocationCache updated = repository.save(entry);
                log.info("Geocoding cache HIT [key={}, provider={}, hits={}]",
                        shortKey(cacheKey), updated.getProvider(), updated.getHitCount());
                return Optional.of(updated);
            });
        }
    }

    public void saveSuccessfulResult(
            String cacheKey,
            String normalizedQuery,
            String formattedAddress,
            BigDecimal latitude,
            BigDecimal longitude,
            String provider) {
        if (formattedAddress == null || formattedAddress.isBlank() || latitude == null || longitude == null) {
            return;
        }
        saveSuccessfulResult(
                cacheKey,
                normalizedQuery,
                List.of(new LocationSearchResponse.Suggestion(formattedAddress, latitude, longitude)),
                provider);
    }

    public void saveSuccessfulResult(
            String cacheKey,
            String normalizedQuery,
            List<LocationSearchResponse.Suggestion> suggestions,
            String provider) {
        if (!isGeocodeCacheActive()) {
            return;
        }
        if (normalizedQuery == null || normalizedQuery.isBlank() || suggestions == null || suggestions.isEmpty()) {
            return;
        }
        LocationSearchResponse.Suggestion primary = suggestions.get(0);
        if (primary.formattedAddress() == null || primary.formattedAddress().isBlank()
                || primary.latitude() == null || primary.longitude() == null) {
            return;
        }

        String suggestionsJson = null;
        try {
            suggestionsJson = objectMapper.writeValueAsString(suggestions);
        } catch (Exception ex) {
            log.warn("Could not serialize geocode suggestions [key={}]: {}", shortKey(cacheKey), ex.getMessage());
        }

        Duration ttl = properties.getCacheExpirationDuration();
        LocalDateTime now = currentTimeInUsageZone();
        LocalDateTime expiresAt = now.plus(ttl);
        String resolvedProvider = (provider == null || provider.isBlank()) ? DEFAULT_PROVIDER : provider.trim();
        final String serialized = suggestionsJson;

        synchronized (writeLock) {
            try {
                upsertGeocode(cacheKey, normalizedQuery, primary.formattedAddress(),
                        primary.latitude(), primary.longitude(), serialized, resolvedProvider, now, expiresAt);
            } catch (DataIntegrityViolationException ex) {
                log.debug("Concurrent geocode cache insert detected [key={}], retrying update", shortKey(cacheKey));
                upsertGeocode(cacheKey, normalizedQuery, primary.formattedAddress(),
                        primary.latitude(), primary.longitude(), serialized, resolvedProvider, now, expiresAt);
            }
        }
    }

    public List<LocationSearchResponse.Suggestion> extractSuggestions(LocationCache entry) {
        if (entry == null) {
            return List.of();
        }
        if (entry.getSuggestionsJson() != null && !entry.getSuggestionsJson().isBlank()) {
            try {
                List<LocationSearchResponse.Suggestion> parsed = objectMapper.readValue(
                        entry.getSuggestionsJson(), new TypeReference<>() {});
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            } catch (Exception ex) {
                log.warn("Failed to deserialize geocode suggestions [key={}]: {}",
                        shortKey(entry.getCacheKey()), ex.getMessage());
            }
        }
        return List.of(new LocationSearchResponse.Suggestion(
                entry.getFormattedAddress(), entry.getLatitude(), entry.getLongitude()));
    }

    public Optional<List<NearbyStayDto>> findValidPlacesEntry(String cacheKey) {
        if (placesRepository == null || !isPlacesCacheActive()) {
            return Optional.empty();
        }
        LocalDateTime now = currentTimeInUsageZone();
        synchronized (writeLock) {
            return requiresNewTx.execute(status -> {
                Optional<PlacesCache> existing = placesRepository.findByCacheKey(cacheKey);
                if (existing.isEmpty()) {
                    return Optional.empty();
                }
                PlacesCache entry = existing.get();
                if (entry.isExpiredAt(now)) {
                    log.debug("Places cache EXPIRED [key={}]", shortKey(cacheKey));
                    return Optional.empty();
                }
                try {
                    List<NearbyStayDto> parsed = objectMapper.readValue(
                            entry.getPayloadJson(), new TypeReference<>() {});
                    entry.setHitCount(entry.getHitCount() + 1);
                    entry.setLastAccessedAt(now);
                    placesRepository.save(entry);
                    log.info("Places cache HIT [key={}, items={}, hits={}]",
                            shortKey(cacheKey), parsed.size(), entry.getHitCount());
                    return Optional.of(parsed);
                } catch (Exception ex) {
                    log.warn("Failed to deserialize cached Places entry [key={}]: {}",
                            shortKey(cacheKey), ex.getMessage());
                    return Optional.empty();
                }
            });
        }
    }

    public void savePlacesResult(String cacheKey, String querySummary, List<NearbyStayDto> stays) {
        if (placesRepository == null || !isPlacesCacheActive() || stays == null || stays.isEmpty()) {
            return;
        }
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(stays);
        } catch (Exception ex) {
            log.warn("Could not serialize Places result [key={}]: {}", shortKey(cacheKey), ex.getMessage());
            return;
        }

        Duration ttl = properties.getPlaces().getCacheExpirationDuration();
        LocalDateTime now = currentTimeInUsageZone();
        LocalDateTime expiresAt = now.plus(ttl);

        synchronized (writeLock) {
            try {
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, stays.size());
            } catch (DataIntegrityViolationException ex) {
                log.debug("Concurrent places cache insert detected [key={}], retrying update", shortKey(cacheKey));
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, stays.size());
            }
        }
    }

    public Optional<ExploreRouteDto> findValidRouteEntry(String cacheKey) {
        if (placesRepository == null || !isPlacesCacheActive()) {
            return Optional.empty();
        }
        LocalDateTime now = currentTimeInUsageZone();
        synchronized (writeLock) {
            return requiresNewTx.execute(status -> {
                Optional<PlacesCache> existing = placesRepository.findByCacheKey(cacheKey);
                if (existing.isEmpty()) {
                    return Optional.empty();
                }
                PlacesCache entry = existing.get();
                if (entry.isExpiredAt(now)) {
                    log.debug("Route cache EXPIRED [key={}]", shortKey(cacheKey));
                    return Optional.empty();
                }
                try {
                    ExploreRouteDto parsed = objectMapper.readValue(entry.getPayloadJson(), ExploreRouteDto.class);
                    entry.setHitCount(entry.getHitCount() + 1);
                    entry.setLastAccessedAt(now);
                    placesRepository.save(entry);
                    log.info("Route cache HIT [key={}, hits={}]", shortKey(cacheKey), entry.getHitCount());
                    return Optional.of(new ExploreRouteDto(
                            parsed.available(), true, parsed.distanceKm(),
                            parsed.durationMinutes(), parsed.polylineLatLon(), parsed.message()));
                } catch (Exception ex) {
                    log.warn("Failed to deserialize cached route [key={}]: {}", shortKey(cacheKey), ex.getMessage());
                    return Optional.empty();
                }
            });
        }
    }

    public void saveRouteResult(String cacheKey, String querySummary, ExploreRouteDto routeDto) {
        if (placesRepository == null || !isPlacesCacheActive() || routeDto == null || !routeDto.available()) {
            return;
        }
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(routeDto);
        } catch (Exception ex) {
            log.warn("Could not serialize route [key={}]: {}", shortKey(cacheKey), ex.getMessage());
            return;
        }
        Duration ttl = properties.getPlaces().getCacheExpirationDuration();
        LocalDateTime now = currentTimeInUsageZone();
        LocalDateTime expiresAt = now.plus(ttl);
        synchronized (writeLock) {
            try {
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, 1);
            } catch (DataIntegrityViolationException ex) {
                log.debug("Concurrent route cache insert detected [key={}], retrying update", shortKey(cacheKey));
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, 1);
            }
        }
    }

    public Optional<List<DiscoveredHospitalDto>> findValidHospitalDiscoveryEntry(String cacheKey) {
        return findValidTypedPlacesList(cacheKey, new TypeReference<>() {}, "Hospital discovery");
    }

    public void saveHospitalDiscoveryResult(String cacheKey, String querySummary, List<DiscoveredHospitalDto> items) {
        saveTypedPlacesList(cacheKey, querySummary, items, "Hospital discovery");
    }

    public Optional<List<CitySuggestionDto>> findValidCitySuggestions(String cacheKey) {
        return findValidTypedPlacesList(cacheKey, new TypeReference<>() {}, "City autocomplete");
    }

    public void saveCitySuggestions(String cacheKey, String querySummary, List<CitySuggestionDto> items) {
        saveTypedPlacesList(cacheKey, querySummary, items, "City autocomplete");
    }

    private <T> Optional<List<T>> findValidTypedPlacesList(String cacheKey, TypeReference<List<T>> typeRef, String label) {
        if (placesRepository == null || !isPlacesCacheActive()) {
            return Optional.empty();
        }
        LocalDateTime now = currentTimeInUsageZone();
        synchronized (writeLock) {
            return requiresNewTx.execute(status -> {
                Optional<PlacesCache> existing = placesRepository.findByCacheKey(cacheKey);
                if (existing.isEmpty()) {
                    return Optional.empty();
                }
                PlacesCache entry = existing.get();
                if (entry.isExpiredAt(now)) {
                    return Optional.empty();
                }
                try {
                    List<T> parsed = objectMapper.readValue(entry.getPayloadJson(), typeRef);
                    entry.setHitCount(entry.getHitCount() + 1);
                    entry.setLastAccessedAt(now);
                    placesRepository.save(entry);
                    log.info("{} cache HIT [key={}, items={}, hits={}]", label, shortKey(cacheKey), parsed.size(), entry.getHitCount());
                    return Optional.of(parsed);
                } catch (Exception ex) {
                    log.warn("Failed to deserialize {} cache [key={}]: {}", label, shortKey(cacheKey), ex.getMessage());
                    return Optional.empty();
                }
            });
        }
    }

    private <T> void saveTypedPlacesList(String cacheKey, String querySummary, List<T> items, String label) {
        if (placesRepository == null || !isPlacesCacheActive() || items == null || items.isEmpty()) {
            return;
        }
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(items);
        } catch (Exception ex) {
            log.warn("Could not serialize {} result [key={}]: {}", label, shortKey(cacheKey), ex.getMessage());
            return;
        }
        Duration ttl = properties.getPlaces().getCacheExpirationDuration();
        LocalDateTime now = currentTimeInUsageZone();
        LocalDateTime expiresAt = now.plus(ttl);
        synchronized (writeLock) {
            try {
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, items.size());
            } catch (DataIntegrityViolationException ex) {
                upsertPlaces(cacheKey, querySummary, payloadJson, now, expiresAt, items.size());
            }
        }
    }

    public int purgeExpiredEntries() {
        LocalDateTime now = currentTimeInUsageZone();
        synchronized (writeLock) {
            Integer deleted = requiresNewTx.execute(status -> {
                int count = repository.deleteExpiredAtOrBefore(now);
                if (placesRepository != null) {
                    count += placesRepository.deleteExpiredAtOrBefore(now);
                }
                return count;
            });
            return deleted != null ? deleted : 0;
        }
    }

    private void upsertGeocode(
            String cacheKey,
            String normalizedQuery,
            String formattedAddress,
            BigDecimal latitude,
            BigDecimal longitude,
            String suggestionsJson,
            String provider,
            LocalDateTime now,
            LocalDateTime expiresAt) {
        requiresNewTx.executeWithoutResult(status -> {
            LocationCache entry = repository.findByCacheKey(cacheKey).orElseGet(LocationCache::new);
            entry.setCacheKey(cacheKey);
            entry.setNormalizedQuery(normalizedQuery);
            entry.setFormattedAddress(formattedAddress);
            entry.setLatitude(latitude);
            entry.setLongitude(longitude);
            entry.setSuggestionsJson(suggestionsJson);
            entry.setProvider(provider);
            if (entry.getCreatedAt() == null) {
                entry.setCreatedAt(now);
            }
            entry.setLastAccessedAt(now);
            entry.setExpiresAt(expiresAt);
            repository.save(entry);
            log.info("Geocoding cache SAVED [key={}, provider={}, expiresAt={}]",
                    shortKey(cacheKey), provider, expiresAt);
        });
    }

    private void upsertPlaces(
            String cacheKey,
            String querySummary,
            String payloadJson,
            LocalDateTime now,
            LocalDateTime expiresAt,
            int count) {
        requiresNewTx.executeWithoutResult(status -> {
            PlacesCache entry = placesRepository.findByCacheKey(cacheKey).orElseGet(PlacesCache::new);
            entry.setCacheKey(cacheKey);
            entry.setQuerySummary(querySummary);
            entry.setPayloadJson(payloadJson);
            entry.setProvider(DEFAULT_PROVIDER);
            if (entry.getCreatedAt() == null) {
                entry.setCreatedAt(now);
            }
            entry.setLastAccessedAt(now);
            entry.setExpiresAt(expiresAt);
            placesRepository.save(entry);
            log.info("Places cache SAVED [key={}, items={}, expiresAt={}]",
                    shortKey(cacheKey), count, expiresAt);
        });
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private LocalDateTime currentTimeInUsageZone() {
        return clock.instant().atZone(properties.resolveUsageZoneId()).toLocalDateTime();
    }

    private boolean isGeocodeCacheActive() {
        return properties.isCacheEnabled() && properties.getCacheExpirationHours() > 0;
    }

    private boolean isPlacesCacheActive() {
        return properties.isCacheEnabled() && properties.getPlaces().getCacheExpirationHours() > 0;
    }
}
