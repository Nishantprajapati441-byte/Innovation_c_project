package com.carejourney.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Daily estimated usage counters persisted in MySQL for {@link com.carejourney.service.CreditGuard}.
 * Tracks estimated application-side Geoapify usage (distinct from live Geoapify dashboard telemetry)
 * across successful external requests, failed requests, cache hits, blocked requests, and
 * per-operation estimated credits.
 */
@Entity
@Table(name = "geoapify_daily_usage")
public class GeoapifyDailyUsage {

    @Id
    @Column(name = "usage_date", nullable = false)
    private LocalDate usageDate;

    @Column(name = "total_requests", nullable = false)
    private long totalRequests = 0L;

    @Column(name = "cache_hits", nullable = false)
    private long cacheHits = 0L;

    @Column(name = "successful_external_requests", nullable = false)
    private long successfulExternalRequests = 0L;

    @Column(name = "failed_requests", nullable = false)
    private long failedRequests = 0L;

    @Column(name = "blocked_requests", nullable = false)
    private long blockedRequests = 0L;

    @Column(name = "estimated_credits_used", nullable = false)
    private int estimatedCreditsUsed = 0;

    @Column(name = "geocode_credits_used", nullable = false)
    private int geocodeCreditsUsed = 0;

    @Column(name = "places_credits_used", nullable = false)
    private int placesCreditsUsed = 0;

    @Column(name = "routing_credits_used", nullable = false)
    private int routingCreditsUsed = 0;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public LocalDate getUsageDate() {
        return usageDate;
    }

    public void setUsageDate(LocalDate usageDate) {
        this.usageDate = usageDate;
    }

    public long getTotalRequests() {
        return totalRequests;
    }

    public void setTotalRequests(long totalRequests) {
        this.totalRequests = totalRequests;
    }

    public long getCacheHits() {
        return cacheHits;
    }

    public void setCacheHits(long cacheHits) {
        this.cacheHits = cacheHits;
    }

    public long getSuccessfulExternalRequests() {
        return successfulExternalRequests;
    }

    public void setSuccessfulExternalRequests(long successfulExternalRequests) {
        this.successfulExternalRequests = successfulExternalRequests;
    }

    public long getFailedRequests() {
        return failedRequests;
    }

    public void setFailedRequests(long failedRequests) {
        this.failedRequests = failedRequests;
    }

    public long getBlockedRequests() {
        return blockedRequests;
    }

    public void setBlockedRequests(long blockedRequests) {
        this.blockedRequests = blockedRequests;
    }

    public int getEstimatedCreditsUsed() {
        return estimatedCreditsUsed;
    }

    public void setEstimatedCreditsUsed(int estimatedCreditsUsed) {
        this.estimatedCreditsUsed = estimatedCreditsUsed;
    }

    public int getGeocodeCreditsUsed() {
        return geocodeCreditsUsed;
    }

    public void setGeocodeCreditsUsed(int geocodeCreditsUsed) {
        this.geocodeCreditsUsed = geocodeCreditsUsed;
    }

    public int getPlacesCreditsUsed() {
        return placesCreditsUsed;
    }

    public void setPlacesCreditsUsed(int placesCreditsUsed) {
        this.placesCreditsUsed = placesCreditsUsed;
    }

    public int getRoutingCreditsUsed() {
        return routingCreditsUsed;
    }

    public void setRoutingCreditsUsed(int routingCreditsUsed) {
        this.routingCreditsUsed = routingCreditsUsed;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
