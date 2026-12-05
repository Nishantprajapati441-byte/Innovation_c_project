package com.carejourney.config;

import com.carejourney.service.GeoapifyOperation;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Typed configuration properties for Geoapify Geocoding & Places APIs,
 * MySQL cache expiration, usage timezone, and CreditGuard budget controls.
 *
 * <p>Credit assumptions grounded in Geoapify pricing:
 * - Geocoding API costs 1 credit per request.
 * - Places API costs 1 credit per 20 returned places (ceil(limit / 20.0) * creditsPer20Results).
 */
@ConfigurationProperties(prefix = "carejourney.geoapify")
public class GeoapifyProperties {

    private boolean enabled = true;
    private String apiKey = "";
    private String baseUrl = "https://api.geoapify.com";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;

    private boolean cacheEnabled = true;
    private long cacheExpirationHours = 168;

    private int providerDailyLimit = 3000;
    private int dailyCreditBudget = 2500;
    private int emergencyReserveCredits = 500;
    private String usageTimezone = "Asia/Kolkata";
    private int creditsPerGeocode = 1;
    private int creditsPerPlaces = 1;

    private Places places = new Places();

    public static class Places {
        private boolean enabled = true;
        private int defaultRadiusKm = 5;
        private int maxResults = 10;
        private long cacheExpirationHours = 24;
        private int creditsPer20Results = 1;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getDefaultRadiusKm() {
            return defaultRadiusKm;
        }

        public void setDefaultRadiusKm(int defaultRadiusKm) {
            this.defaultRadiusKm = defaultRadiusKm;
        }

        public int getMaxResults() {
            return maxResults;
        }

        public void setMaxResults(int maxResults) {
            this.maxResults = maxResults;
        }

        public long getCacheExpirationHours() {
            return cacheExpirationHours;
        }

        public void setCacheExpirationHours(long cacheExpirationHours) {
            this.cacheExpirationHours = cacheExpirationHours;
        }

        public Duration getCacheExpirationDuration() {
            return Duration.ofHours(Math.max(0L, cacheExpirationHours));
        }

        public int getCreditsPer20Results() {
            return creditsPer20Results;
        }

        public void setCreditsPer20Results(int creditsPer20Results) {
            this.creditsPer20Results = creditsPer20Results;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public boolean isCacheEnabled() {
        return cacheEnabled;
    }

    public void setCacheEnabled(boolean cacheEnabled) {
        this.cacheEnabled = cacheEnabled;
    }

    public long getCacheExpirationHours() {
        return cacheExpirationHours;
    }

    public void setCacheExpirationHours(long cacheExpirationHours) {
        this.cacheExpirationHours = cacheExpirationHours;
    }

    public Duration getCacheExpirationDuration() {
        return Duration.ofHours(Math.max(0L, cacheExpirationHours));
    }

    public int getProviderDailyLimit() {
        return providerDailyLimit;
    }

    public void setProviderDailyLimit(int providerDailyLimit) {
        this.providerDailyLimit = providerDailyLimit;
    }

    public int getDailyCreditBudget() {
        return dailyCreditBudget;
    }

    public void setDailyCreditBudget(int dailyCreditBudget) {
        this.dailyCreditBudget = dailyCreditBudget;
    }

    public int getEmergencyReserveCredits() {
        return emergencyReserveCredits;
    }

    public void setEmergencyReserveCredits(int emergencyReserveCredits) {
        this.emergencyReserveCredits = emergencyReserveCredits;
    }

    public String getUsageTimezone() {
        return usageTimezone;
    }

    public void setUsageTimezone(String usageTimezone) {
        this.usageTimezone = usageTimezone;
    }

    public ZoneId resolveUsageZoneId() {
        if (usageTimezone == null || usageTimezone.isBlank()) {
            return ZoneId.of("Asia/Kolkata");
        }
        try {
            return ZoneId.of(usageTimezone.trim());
        } catch (Exception ex) {
            return ZoneOffset.UTC;
        }
    }

    public int getCreditsPerGeocode() {
        return creditsPerGeocode;
    }

    public void setCreditsPerGeocode(int creditsPerGeocode) {
        this.creditsPerGeocode = creditsPerGeocode;
    }

    public int getCreditsPerPlaces() {
        return creditsPerPlaces;
    }

    public void setCreditsPerPlaces(int creditsPerPlaces) {
        this.creditsPerPlaces = creditsPerPlaces;
    }

    public Places getPlaces() {
        return places;
    }

    public void setPlaces(Places places) {
        this.places = places != null ? places : new Places();
    }

    /**
     * Estimates credit cost for the given Geoapify operation:
     * - GEOCODE: {@code creditsPerGeocode} (default 1 per request).
     * - PLACES: {@code max(creditsPerPlaces, ceil(maxResults / 20.0) * creditsPer20Results)}.
     */
    public int getCreditCost(GeoapifyOperation operation) {
        if (operation == GeoapifyOperation.PLACES) {
            return getCreditCostForPlaces(places.getMaxResults());
        }
        if (operation == GeoapifyOperation.ROUTING) {
            return 1;
        }
        return Math.max(1, creditsPerGeocode);
    }

    /**
     * Computes actual estimated Geoapify Places API credit cost for an explicit result limit
     * ({@code ceil(limit / 20.0) * creditsPer20Results}, minimum {@code creditsPerPlaces}).
     */
    public int getCreditCostForPlaces(int requestedLimit) {
        int limit = Math.max(1, requestedLimit);
        int batchesOf20 = (limit + 19) / 20;
        int computed = batchesOf20 * Math.max(1, places.getCreditsPer20Results());
        return Math.max(Math.max(1, creditsPerPlaces), computed);
    }

    public int effectiveDailyBudget() {
        int reserve = Math.max(0, emergencyReserveCredits);
        int ceilingWithReserve = providerDailyLimit > 0
                ? Math.max(0, providerDailyLimit - reserve)
                : Integer.MAX_VALUE;
        return Math.max(0, Math.min(dailyCreditBudget, ceilingWithReserve));
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}
