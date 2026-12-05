package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.entity.GeoapifyDailyUsage;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Tracks estimated application-side daily Geoapify credit usage (distinct from
 * live Geoapify dashboard billing telemetry) in the configured usage timezone,
 * reserves credits atomically across concurrent callers, enforces a conservative
 * internal daily budget + emergency reserve, and separates cache hits,
 * successful external requests, failed requests, and blocked requests.
 */
@Service
public class CreditGuard {

    public static final String ESTIMATION_DISCLAIMER =
            "Estimated application-side Geoapify usage only; consult the Geoapify dashboard for authoritative provider quota consumption.";

    private static final Logger log = LoggerFactory.getLogger(CreditGuard.class);

    public record ReservationDecision(
            boolean allowed,
            int reservedCost,
            int estimatedCreditsUsed,
            int effectiveDailyBudget,
            int remainingBudgetCredits,
            int emergencyReserveCredits
    ) {}

    public record UsageSnapshot(
            LocalDate usageDate,
            String usageTimezone,
            long totalRequests,
            long cacheHits,
            long successfulExternalRequests,
            long failedRequests,
            long blockedRequests,
            int estimatedCreditsUsed,
            int geocodeCreditsUsed,
            int placesCreditsUsed,
            int effectiveDailyBudget,
            int configuredDailyBudget,
            int emergencyReserveCredits,
            int remainingBudgetCredits,
            String estimationDisclaimer
    ) {}

    private final GeoapifyDailyUsageRepository usageRepository;
    private final GeoapifyProperties properties;
    private final TransactionTemplate requiresNewTx;
    private final Clock clock;
    private final Object guardLock = new Object();

    @Autowired
    public CreditGuard(
            GeoapifyDailyUsageRepository usageRepository,
            GeoapifyProperties properties,
            PlatformTransactionManager transactionManager) {
        this(usageRepository, properties, transactionManager, Clock.systemDefaultZone());
    }

    public CreditGuard(
            GeoapifyDailyUsageRepository usageRepository,
            GeoapifyProperties properties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.usageRepository = usageRepository;
        this.properties = properties;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    public void recordCacheHit() {
        ZoneId zone = properties.resolveUsageZoneId();
        ZonedDateTime zonedNow = clock.instant().atZone(zone);
        LocalDate usageDate = zonedNow.toLocalDate();
        LocalDateTime now = zonedNow.toLocalDateTime();

        synchronized (guardLock) {
            requiresNewTx.executeWithoutResult(status -> {
                GeoapifyDailyUsage usage = loadOrCreate(usageDate, now);
                usage.setTotalRequests(usage.getTotalRequests() + 1);
                usage.setCacheHits(usage.getCacheHits() + 1);
                usage.setUpdatedAt(now);
                usageRepository.save(usage);
            });
        }
    }

    public void recordConfigurationFailure() {
        ZoneId zone = properties.resolveUsageZoneId();
        ZonedDateTime zonedNow = clock.instant().atZone(zone);
        LocalDate usageDate = zonedNow.toLocalDate();
        LocalDateTime now = zonedNow.toLocalDateTime();

        synchronized (guardLock) {
            requiresNewTx.executeWithoutResult(status -> {
                GeoapifyDailyUsage usage = loadOrCreate(usageDate, now);
                usage.setTotalRequests(usage.getTotalRequests() + 1);
                usage.setFailedRequests(usage.getFailedRequests() + 1);
                usage.setUpdatedAt(now);
                usageRepository.save(usage);
            });
        }
    }

    /**
     * Atomically reserves estimated credits for one outbound Geoapify operation
     * in the configured application timezone, blocking cleanly if the internal
     * daily budget would be exceeded (leaving the emergency reserve untouched).
     */
    public ReservationDecision tryReserveCredit(GeoapifyOperation operation) {
        return tryReserveCredit(operation, properties.getCreditCost(operation));
    }

    /**
     * Atomically reserves estimated credits using an explicit cost (for example Places requests
     * whose credit consumption scales per 20-result batch).
     */
    public ReservationDecision tryReserveCredit(GeoapifyOperation operation, int explicitCost) {
        int cost = Math.max(1, explicitCost);
        int effectiveBudget = properties.effectiveDailyBudget();
        ZoneId zone = properties.resolveUsageZoneId();
        ZonedDateTime zonedNow = clock.instant().atZone(zone);
        LocalDate usageDate = zonedNow.toLocalDate();
        LocalDateTime now = zonedNow.toLocalDateTime();

        synchronized (guardLock) {
            return requiresNewTx.execute(status -> {
                GeoapifyDailyUsage usage = loadOrCreate(usageDate, now);
                usage.setTotalRequests(usage.getTotalRequests() + 1);

                int currentCredits = usage.getEstimatedCreditsUsed();
                if (currentCredits + cost > effectiveBudget) {
                    usage.setBlockedRequests(usage.getBlockedRequests() + 1);
                    usage.setUpdatedAt(now);
                    usageRepository.save(usage);
                    int remaining = Math.max(0, effectiveBudget - currentCredits);
                    log.warn("CreditGuard BLOCKED {} call [date={}, tz={}, estCredits={}/{}, emergencyReserve={}, blocked={}]",
                            operation, usageDate, zone, currentCredits, effectiveBudget,
                            properties.getEmergencyReserveCredits(), usage.getBlockedRequests());
                    return new ReservationDecision(
                            false, 0, currentCredits, effectiveBudget,
                            remaining, properties.getEmergencyReserveCredits());
                }

                int nextCredits = currentCredits + cost;
                usage.setEstimatedCreditsUsed(nextCredits);
                if (operation == GeoapifyOperation.PLACES) {
                    usage.setPlacesCreditsUsed(usage.getPlacesCreditsUsed() + cost);
                } else if (operation == GeoapifyOperation.ROUTING) {
                    usage.setRoutingCreditsUsed(usage.getRoutingCreditsUsed() + cost);
                } else {
                    usage.setGeocodeCreditsUsed(usage.getGeocodeCreditsUsed() + cost);
                }
                usage.setUpdatedAt(now);
                usageRepository.save(usage);

                int remaining = Math.max(0, effectiveBudget - nextCredits);
                log.info("CreditGuard RESERVED {} credits={} [date={}, tz={}, estUsed={}/{}, remaining={}, reserve={}]",
                        operation, cost, usageDate, zone, nextCredits, effectiveBudget,
                        remaining, properties.getEmergencyReserveCredits());
                return new ReservationDecision(
                        true, cost, nextCredits, effectiveBudget,
                        remaining, properties.getEmergencyReserveCredits());
            });
        }
    }

    public void recordExternalSuccess(GeoapifyOperation operation) {
        ZoneId zone = properties.resolveUsageZoneId();
        ZonedDateTime zonedNow = clock.instant().atZone(zone);
        LocalDate usageDate = zonedNow.toLocalDate();
        LocalDateTime now = zonedNow.toLocalDateTime();

        synchronized (guardLock) {
            requiresNewTx.executeWithoutResult(status -> {
                GeoapifyDailyUsage usage = loadOrCreate(usageDate, now);
                usage.setSuccessfulExternalRequests(usage.getSuccessfulExternalRequests() + 1);
                usage.setUpdatedAt(now);
                usageRepository.save(usage);
            });
        }
    }

    public void recordExternalFailure(GeoapifyOperation operation) {
        ZoneId zone = properties.resolveUsageZoneId();
        ZonedDateTime zonedNow = clock.instant().atZone(zone);
        LocalDate usageDate = zonedNow.toLocalDate();
        LocalDateTime now = zonedNow.toLocalDateTime();

        synchronized (guardLock) {
            requiresNewTx.executeWithoutResult(status -> {
                GeoapifyDailyUsage usage = loadOrCreate(usageDate, now);
                usage.setFailedRequests(usage.getFailedRequests() + 1);
                usage.setUpdatedAt(now);
                usageRepository.save(usage);
                log.warn("CreditGuard recorded failed external {} request [date={}, tz={}, failures={}, estCredits={}]",
                        operation, usageDate, zone, usage.getFailedRequests(), usage.getEstimatedCreditsUsed());
            });
        }
    }

    public UsageSnapshot getTodayUsage() {
        ZoneId zone = properties.resolveUsageZoneId();
        return getUsageForDate(clock.instant().atZone(zone).toLocalDate());
    }

    public UsageSnapshot getUsageForDate(LocalDate date) {
        int effectiveBudget = properties.effectiveDailyBudget();
        String zoneId = properties.resolveUsageZoneId().getId();
        synchronized (guardLock) {
            return requiresNewTx.execute(status -> {
                GeoapifyDailyUsage usage = usageRepository.findById(date).orElse(null);
                long total = usage != null ? usage.getTotalRequests() : 0L;
                long hits = usage != null ? usage.getCacheHits() : 0L;
                long successes = usage != null ? usage.getSuccessfulExternalRequests() : 0L;
                long failures = usage != null ? usage.getFailedRequests() : 0L;
                long blocked = usage != null ? usage.getBlockedRequests() : 0L;
                int estUsed = usage != null ? usage.getEstimatedCreditsUsed() : 0;
                int geocodeUsed = usage != null ? usage.getGeocodeCreditsUsed() : 0;
                int placesUsed = usage != null ? usage.getPlacesCreditsUsed() : 0;
                int routingUsed = usage != null ? usage.getRoutingCreditsUsed() : 0;
                int remaining = Math.max(0, effectiveBudget - estUsed);
                return new UsageSnapshot(
                        date, zoneId, total, hits, successes, failures, blocked,
                        estUsed, geocodeUsed, placesUsed,
                        effectiveBudget, properties.getDailyCreditBudget(),
                        properties.getEmergencyReserveCredits(), remaining,
                        ESTIMATION_DISCLAIMER
                );
            });
        }
    }

    private GeoapifyDailyUsage loadOrCreate(LocalDate date, LocalDateTime now) {
        return usageRepository.findById(date).orElseGet(() -> {
            GeoapifyDailyUsage created = new GeoapifyDailyUsage();
            created.setUsageDate(date);
            created.setUpdatedAt(now);
            return created;
        });
    }
}
