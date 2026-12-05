package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.GeoapifyGeocodeResponse;
import com.carejourney.dto.GeoapifyPlacesResponse;
import com.carejourney.dto.GeoapifyRouteResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Low-level HTTP client for Geoapify APIs (Geocoding v1 and Places v2) built on
 * Spring Boot's {@link RestClient} with explicit connect/read timeouts and strict
 * API-key redaction across logs and error messages.
 */
@Component
public class GeoapifyClient {

    public static final String ACCOMMODATION_CATEGORIES =
            "accommodation.hotel,accommodation.guest_house,accommodation.apartment,accommodation";

    public static final String HOSPITAL_CATEGORIES = "healthcare.hospital";

    private static final Logger log = LoggerFactory.getLogger(GeoapifyClient.class);
    private static final Pattern API_KEY_QUERY_PATTERN = Pattern.compile("(?i)(apiKey=)[^&\\s]+");

    private final GeoapifyProperties properties;
    private final RestClient restClient;

    @Autowired
    public GeoapifyClient(GeoapifyProperties properties, RestClient.Builder restClientBuilder) {
        this(properties, buildConfiguredRestClient(properties, restClientBuilder));
    }

    public GeoapifyClient(GeoapifyProperties properties, RestClient restClient) {
        this.properties = properties;
        this.restClient = restClient;
    }

    private static RestClient buildConfiguredRestClient(
            GeoapifyProperties properties,
            RestClient.Builder restClientBuilder) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(Math.max(500, properties.getConnectTimeoutMs())));
        requestFactory.setReadTimeout(Duration.ofMillis(Math.max(500, properties.getReadTimeoutMs())));
        return restClientBuilder
                .baseUrl(normalizeBaseUrl(properties.getBaseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    private static String normalizeBaseUrl(String rawBaseUrl) {
        String base = (rawBaseUrl == null || rawBaseUrl.isBlank())
                ? "https://api.geoapify.com"
                : rawBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    public record GeocodeClientResult(
            boolean requestSucceeded,
            Optional<GeoapifyGeocodeResponse.Feature> firstFeature,
            List<GeoapifyGeocodeResponse.Feature> features,
            String errorMessage
    ) {
        public GeocodeClientResult(
                boolean requestSucceeded,
                Optional<GeoapifyGeocodeResponse.Feature> firstFeature,
                String errorMessage) {
            this(
                    requestSucceeded,
                    firstFeature != null ? firstFeature : Optional.empty(),
                    (firstFeature != null && firstFeature.isPresent()) ? List.of(firstFeature.get()) : List.of(),
                    errorMessage
            );
        }

        static GeocodeClientResult found(GeoapifyGeocodeResponse.Feature feature) {
            return new GeocodeClientResult(true, Optional.of(feature), List.of(feature), null);
        }

        static GeocodeClientResult found(List<GeoapifyGeocodeResponse.Feature> features) {
            List<GeoapifyGeocodeResponse.Feature> safe = features != null ? List.copyOf(features) : List.of();
            Optional<GeoapifyGeocodeResponse.Feature> first = safe.isEmpty() ? Optional.empty() : Optional.of(safe.get(0));
            return new GeocodeClientResult(true, first, safe, null);
        }

        static GeocodeClientResult empty() {
            return new GeocodeClientResult(true, Optional.empty(), List.of(), null);
        }

        static GeocodeClientResult error(String message) {
            return new GeocodeClientResult(false, Optional.empty(), List.of(), message);
        }
    }

    public record PlacesClientResult(
            boolean requestSucceeded,
            List<GeoapifyPlacesResponse.Feature> features,
            String errorMessage
    ) {
        static PlacesClientResult success(List<GeoapifyPlacesResponse.Feature> features) {
            return new PlacesClientResult(true, features != null ? features : List.of(), null);
        }

        static PlacesClientResult error(String message) {
            return new PlacesClientResult(false, List.of(), message);
        }
    }

    public record RouteClientResult(
            boolean requestSucceeded,
            Optional<GeoapifyRouteResponse.Feature> routeFeature,
            String errorMessage
    ) {
        static RouteClientResult found(GeoapifyRouteResponse.Feature feature) {
            return new RouteClientResult(true, Optional.of(feature), null);
        }

        static RouteClientResult empty() {
            return new RouteClientResult(true, Optional.empty(), null);
        }

        static RouteClientResult error(String message) {
            return new RouteClientResult(false, Optional.empty(), message);
        }
    }

    /**
     * Queries Geoapify {@code /v1/geocode/search} for up to 5 matching address suggestions.
     */
    public GeocodeClientResult geocodeAddress(String normalizedAddress) {
        if (!properties.isEnabled()) {
            return GeocodeClientResult.error("Geoapify location search is disabled.");
        }
        if (!properties.hasApiKey()) {
            return GeocodeClientResult.error("Geoapify API key is not configured.");
        }

        HttpFetchResult<GeoapifyGeocodeResponse> res = executeGet(
                uriBuilder -> uriBuilder
                        .path("/v1/geocode/search")
                        .queryParam("text", "{text}")
                        .queryParam("limit", "{limit}")
                        .queryParam("apiKey", "{apiKey}")
                        .build(normalizedAddress, 5, properties.getApiKey().trim()),
                GeoapifyGeocodeResponse.class,
                "Geoapify geocoding");

        if (!res.succeeded()) {
            return GeocodeClientResult.error(res.errorMessage());
        }
        GeoapifyGeocodeResponse body = res.body();
        if (body == null || body.features() == null || body.features().isEmpty()) {
            return GeocodeClientResult.empty();
        }
        return GeocodeClientResult.found(body.features());
    }

    /**
     * Queries Geoapify {@code /v1/geocode/autocomplete} scoped to Indian cities for city-first maps.
     */
    public GeocodeClientResult cityAutocomplete(String normalizedQuery) {
        if (!properties.isEnabled()) {
            return GeocodeClientResult.error("Geoapify location search is disabled.");
        }
        if (!properties.hasApiKey()) {
            return GeocodeClientResult.error("Geoapify API key is not configured.");
        }

        HttpFetchResult<GeoapifyGeocodeResponse> res = executeGet(
                uriBuilder -> uriBuilder
                        .path("/v1/geocode/autocomplete")
                        .queryParam("text", "{text}")
                        .queryParam("type", "{type}")
                        .queryParam("filter", "{filter}")
                        .queryParam("limit", "{limit}")
                        .queryParam("apiKey", "{apiKey}")
                        .build(normalizedQuery, "city", "countrycode:in", 6, properties.getApiKey().trim()),
                GeoapifyGeocodeResponse.class,
                "Geoapify city autocomplete");

        if (!res.succeeded()) {
            return GeocodeClientResult.error(res.errorMessage());
        }
        GeoapifyGeocodeResponse body = res.body();
        if (body == null || body.features() == null || body.features().isEmpty()) {
            return GeocodeClientResult.empty();
        }
        return GeocodeClientResult.found(body.features());
    }

    /**
     * Queries Geoapify {@code /v2/places} around the given hospital coordinates for accommodation.
     */
    public PlacesClientResult searchNearbyAccommodation(
            BigDecimal latitude,
            BigDecimal longitude,
            int radiusMeters,
            int limit) {
        return searchPlacesInternal(
                ACCOMMODATION_CATEGORIES, latitude, longitude, radiusMeters, limit,
                "Nearby accommodation search is disabled.", "Geoapify places");
    }

    /**
     * Queries Geoapify {@code /v2/places} around a selected city center for external hospitals.
     */
    public PlacesClientResult searchHospitalsNearCity(
            BigDecimal latitude,
            BigDecimal longitude,
            int radiusMeters,
            int limit) {
        return searchPlacesInternal(
                HOSPITAL_CATEGORIES, latitude, longitude, radiusMeters, limit,
                "Live hospital discovery is disabled.", "Geoapify hospital places");
    }

    private PlacesClientResult searchPlacesInternal(
            String categories,
            BigDecimal latitude,
            BigDecimal longitude,
            int radiusMeters,
            int limit,
            String disabledMessage,
            String operationLabel) {
        if (!properties.isEnabled() || !properties.getPlaces().isEnabled()) {
            return PlacesClientResult.error(disabledMessage);
        }
        if (!properties.hasApiKey()) {
            return PlacesClientResult.error("Geoapify API key is not configured.");
        }

        String lonLat = longitude.toPlainString() + "," + latitude.toPlainString();
        String circleFilter = "circle:" + lonLat + "," + radiusMeters;
        String proximityBias = "proximity:" + lonLat;

        HttpFetchResult<GeoapifyPlacesResponse> res = executeGet(
                uriBuilder -> uriBuilder
                        .path("/v2/places")
                        .queryParam("categories", "{categories}")
                        .queryParam("filter", "{filter}")
                        .queryParam("bias", "{bias}")
                        .queryParam("limit", "{limit}")
                        .queryParam("apiKey", "{apiKey}")
                        .build(categories, circleFilter, proximityBias, limit, properties.getApiKey().trim()),
                GeoapifyPlacesResponse.class,
                operationLabel);

        if (!res.succeeded()) {
            return PlacesClientResult.error(res.errorMessage());
        }
        GeoapifyPlacesResponse body = res.body();
        if (body == null || body.features() == null || body.features().isEmpty()) {
            return PlacesClientResult.success(List.of());
        }
        return PlacesClientResult.success(body.features());
    }

    /**
     * Queries Geoapify {@code /v1/routing} between two public coordinate pairs (drive mode).
     */
    public RouteClientResult fetchDriveRoute(
            BigDecimal fromLat,
            BigDecimal fromLon,
            BigDecimal toLat,
            BigDecimal toLon) {
        if (!properties.isEnabled()) {
            return RouteClientResult.error("Geoapify routing is disabled.");
        }
        if (!properties.hasApiKey()) {
            return RouteClientResult.error("Geoapify API key is not configured.");
        }
        if (fromLat == null || fromLon == null || toLat == null || toLon == null) {
            return RouteClientResult.error("Valid origin and destination coordinates are required.");
        }

        String waypoints = fromLat.toPlainString() + "," + fromLon.toPlainString()
                + "|" + toLat.toPlainString() + "," + toLon.toPlainString();

        HttpFetchResult<GeoapifyRouteResponse> res = executeGet(
                uriBuilder -> uriBuilder
                        .path("/v1/routing")
                        .queryParam("waypoints", "{waypoints}")
                        .queryParam("mode", "{mode}")
                        .queryParam("apiKey", "{apiKey}")
                        .build(waypoints, "drive", properties.getApiKey().trim()),
                GeoapifyRouteResponse.class,
                "Geoapify routing");

        if (!res.succeeded()) {
            return RouteClientResult.error(res.errorMessage());
        }
        GeoapifyRouteResponse body = res.body();
        if (body == null || body.features() == null || body.features().isEmpty()) {
            return RouteClientResult.empty();
        }
        return RouteClientResult.found(body.features().get(0));
    }

    private record HttpFetchResult<T>(boolean succeeded, T body, String errorMessage) {}

    private <T> HttpFetchResult<T> executeGet(
            Function<UriBuilder, URI> uriFunction,
            Class<T> responseType,
            String operationLabel) {
        try {
            T body = restClient.get()
                    .uri(uriFunction)
                    .retrieve()
                    .body(responseType);
            return new HttpFetchResult<>(true, body, null);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            log.warn("{} returned HTTP {} ({})", operationLabel, code, redactSecrets(ex.getMessage()));
            if (code == 401 || code == 403) {
                return new HttpFetchResult<>(false, null, "Location lookup authentication failed. Check the Geoapify API key configuration.");
            }
            if (code == 429) {
                return new HttpFetchResult<>(false, null, "Location service rate limit reached. Please try again shortly.");
            }
            if (code == 400) {
                return new HttpFetchResult<>(false, null, "The location search request could not be processed.");
            }
            return new HttpFetchResult<>(false, null, "Location service returned an error (HTTP " + code + ").");
        } catch (ResourceAccessException ex) {
            boolean timedOut = hasCause(ex, SocketTimeoutException.class);
            log.warn("{} {} ({})",
                    operationLabel,
                    timedOut ? "timed out" : "failed due to network error",
                    redactSecrets(ex.getMessage()));
            return new HttpFetchResult<>(false, null, timedOut
                    ? "Location lookup timed out. Please try again."
                    : "Unable to reach the location service.");
        } catch (RestClientException ex) {
            log.warn("{} response error: {}", operationLabel, redactSecrets(ex.getMessage()));
            return new HttpFetchResult<>(false, null, "Received an invalid response from the location service.");
        }
    }

    private String redactSecrets(String rawMessage) {
        if (rawMessage == null) {
            return "unknown error";
        }
        String sanitized = API_KEY_QUERY_PATTERN.matcher(rawMessage).replaceAll("$1***");
        if (properties.hasApiKey()) {
            sanitized = sanitized.replace(properties.getApiKey().trim(), "***");
        }
        return sanitized;
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> targetType) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (targetType.isInstance(cursor)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}
