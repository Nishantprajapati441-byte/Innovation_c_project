package com.carejourney;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.LocationCache;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.LocationCacheRepository;
import com.carejourney.service.CreditGuard;
import com.carejourney.service.GeoapifyClient;
import com.carejourney.service.GeoapifyGeocodingService;
import com.carejourney.service.GeoapifyOperation;
import com.carejourney.service.LocationCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Part 3A & 3B: Geoapify client, MySQL LocationCache persistence/TTL/normalization,
 * CreditGuard daily budget (2500 default / 500 emergency reserve), timezone resets, multi-operation
 * tracking, concurrency safety, security, and centralized enquiry ownership.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GeoapifyGeocodingTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private LocationCacheRepository locationCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanGeoTables() {
        locationCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();
    }

    @Test
    void cacheMissPersistsFullCacheRecordAndDuplicateNormalizedQueriesHitCache() {
        GeoapifyProperties props = enabledProps("secret-test-key-123");
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String json = sampleGeocodeJson("Indraprastha Hospital, Mathura Road, New Delhi 110076, India", 28.540123456, 77.283987654);

        // Cache miss triggers exactly ONE Geoapify call; second normalized variant hits cache
        server.expect(requestTo(containsString("/v1/geocode/search?")))
                .andExpect(requestTo(containsString("text=Sarita%20Vihar%2C%20Delhi%20%26%20NCR")))
                .andExpect(requestTo(containsString("apiKey=secret-test-key-123")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        var missOutcome = service.search("  Sarita   Vihar ,  Delhi & NCR  ");
        var hitOutcome = service.search("sarita vihar,delhi & ncr");
        server.verify();

        assertThat(missOutcome.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(hitOutcome.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(hitOutcome.response().latitude()).isEqualByComparingTo("28.5401235");
        assertThat(hitOutcome.response().longitude()).isEqualByComparingTo("77.2839877");
        assertThat(hitOutcome.response().suggestions()).hasSize(1);

        assertThat(locationCacheRepository.count()).isEqualTo(1L);
        LocationCache stored = locationCacheRepository.findAll().get(0);
        assertThat(stored.getNormalizedQuery()).isEqualTo("Sarita Vihar, Delhi & NCR");
        assertThat(stored.getCacheKey()).hasSize(64);
        assertThat(stored.getFormattedAddress()).isEqualTo("Indraprastha Hospital, Mathura Road, New Delhi 110076, India");
        assertThat(stored.getProvider()).isEqualTo("GEOAPIFY");
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(stored.getExpiresAt()).isAfter(stored.getCreatedAt());
        assertThat(stored.getHitCount()).isEqualTo(1L);

        CreditGuard.UsageSnapshot snapshot = creditGuard.getTodayUsage();
        assertThat(snapshot.totalRequests()).isEqualTo(2L);
        assertThat(snapshot.successfulExternalRequests()).isEqualTo(1L);
        assertThat(snapshot.failedRequests()).isZero();
        assertThat(snapshot.cacheHits()).isEqualTo(1L);
        assertThat(snapshot.blockedRequests()).isZero();
        assertThat(snapshot.estimatedCreditsUsed()).isEqualTo(1);
        assertThat(snapshot.geocodeCreditsUsed()).isEqualTo(1);
    }

    @Test
    void cacheExpirationRefreshesExistingRowWithoutDuplicatingRecord() {
        GeoapifyProperties props = enabledProps("secret-key");
        props.setCacheExpirationHours(24);

        MutableClock mutableClock = new MutableClock(Instant.parse("2026-12-04T08:00:00Z"));
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(containsString("/v1/geocode/search")))
                .andRespond(withSuccess(sampleGeocodeJson("Delhi Old", 28.5000000, 77.2000000), MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/v1/geocode/search")))
                .andRespond(withSuccess(sampleGeocodeJson("Delhi Refreshed", 28.5400000, 77.2800000), MediaType.APPLICATION_JSON));

        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, mutableClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, mutableClock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        var first = service.search("Mathura Road, New Delhi");
        assertThat(first.response().formattedAddress()).isEqualTo("Delhi Old");

        mutableClock.setInstant(Instant.parse("2026-12-05T09:00:00Z"));

        var refreshed = service.search("Mathura Road, New Delhi");
        server.verify();

        assertThat(refreshed.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(refreshed.response().formattedAddress()).isEqualTo("Delhi Refreshed");
        assertThat(locationCacheRepository.count()).isEqualTo(1L);
    }

    @Test
    void creditBudgetDefaultsAndEmergencyReserveBlockExternalCallsOnceExhausted() {
        GeoapifyProperties defaultProps = new GeoapifyProperties();
        assertThat(defaultProps.getDailyCreditBudget()).isEqualTo(2500);
        assertThat(defaultProps.getEmergencyReserveCredits()).isEqualTo(500);
        assertThat(defaultProps.effectiveDailyBudget()).isEqualTo(2500);

        // Emergency reserve caps effective budget even if dailyCreditBudget is set higher than (providerLimit - reserve)
        GeoapifyProperties props = enabledProps("budget-key");
        props.setProviderDailyLimit(5);
        props.setDailyCreditBudget(5);
        props.setEmergencyReserveCredits(2); // blocks after 3 credits, keeping 2-credit emergency reserve intact
        assertThat(props.effectiveDailyBudget()).isEqualTo(3);

        MutableClock clock = new MutableClock(Instant.parse("2026-12-04T10:00:00Z"));
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        for (int i = 1; i <= 3; i++) {
            server.expect(requestTo(containsString("/v1/geocode/search")))
                    .andRespond(withSuccess(sampleGeocodeJson("Addr " + i, 28.5 + i * 0.01, 77.2 + i * 0.01), MediaType.APPLICATION_JSON));
        }

        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, clock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, clock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        assertThat(service.search("Address One Delhi").status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(service.search("Address Two Mumbai").status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(service.search("Address Three Chennai").status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);

        // 4th uncached request must be blocked without hitting external API (emergency reserve protected)
        var blocked = service.search("Address Four Bangalore");
        assertThat(blocked.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.UNAVAILABLE);
        assertThat(blocked.response().error()).containsIgnoringCase("budget");

        // Cache hit still succeeds with zero external call or credit spend
        var cachedHit = service.search("Address One Delhi");
        assertThat(cachedHit.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        server.verify();

        CreditGuard.UsageSnapshot today = creditGuard.getTodayUsage();
        assertThat(today.estimatedCreditsUsed()).isEqualTo(3);
        assertThat(today.effectiveDailyBudget()).isEqualTo(3);
        assertThat(today.emergencyReserveCredits()).isEqualTo(2);
        assertThat(today.successfulExternalRequests()).isEqualTo(3L);
        assertThat(today.blockedRequests()).isEqualTo(1L);
        assertThat(today.cacheHits()).isEqualTo(1L);
        assertThat(today.remainingBudgetCredits()).isZero();
        assertThat(today.estimationDisclaimer()).contains("Estimated application-side");
    }

    @Test
    void creditGuardResetsDailyCountersByTimezoneAndSupportsMultipleOperations() {
        GeoapifyProperties props = enabledProps("tz-key");
        props.setUsageTimezone("Asia/Kolkata"); // UTC+05:30
        props.setCreditsPerGeocode(1);
        props.setCreditsPerPlaces(3);
        props.setDailyCreditBudget(10);
        props.setEmergencyReserveCredits(2);

        // 2026-12-04T18:20:00Z = 2026-12-04T23:50:00+05:30 (still Dec 4 in IST)
        MutableClock clock = new MutableClock(Instant.parse("2026-12-04T18:20:00Z"));
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, clock);

        assertThat(creditGuard.tryReserveCredit(GeoapifyOperation.GEOCODE).allowed()).isTrue();
        assertThat(creditGuard.tryReserveCredit(GeoapifyOperation.PLACES).allowed()).isTrue();
        creditGuard.recordExternalSuccess(GeoapifyOperation.PLACES);

        var dec4 = creditGuard.getTodayUsage();
        assertThat(dec4.usageDate()).isEqualTo(LocalDate.of(2026, 12, 4));
        assertThat(dec4.usageTimezone()).isEqualTo("Asia/Kolkata");
        assertThat(dec4.geocodeCreditsUsed()).isEqualTo(1);
        assertThat(dec4.placesCreditsUsed()).isEqualTo(3);
        assertThat(dec4.estimatedCreditsUsed()).isEqualTo(4);

        // 2026-12-04T18:40:00Z = 2026-12-05T00:10:00+05:30 (already Dec 5 in IST -> counters reset!)
        clock.setInstant(Instant.parse("2026-12-04T18:40:00Z"));
        var dec5 = creditGuard.getTodayUsage();
        assertThat(dec5.usageDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(dec5.estimatedCreditsUsed()).isZero();
        assertThat(dec5.remainingBudgetCredits()).isEqualTo(10);
    }

    @Test
    void failuresAndUnsuccessfulResponsesAreAccountedAndNeverCachedAndNeverLeakApiKey() {
        String apiKey = "super-secret-geo-key";
        GeoapifyProperties props = enabledProps(apiKey);
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(containsString("/v1/geocode/search")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("Invalid apiKey=" + apiKey));
        server.expect(requestTo(containsString("/v1/geocode/search")))
                .andRespond(request -> {
                    throw new ResourceAccessException(
                            "I/O error for \"https://api.geoapify.com/v1/geocode/search?apiKey=" + apiKey + "\": Read timed out",
                            new SocketTimeoutException("Read timed out"));
                });
        server.expect(requestTo(containsString("/v1/geocode/search")))
                .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T11:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        var authError = service.search("Some Valid Address");
        assertThat(authError.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.UNAVAILABLE);
        assertThat(authError.response().error()).doesNotContain(apiKey);

        var timeoutError = service.search("Some Valid Address");
        assertThat(timeoutError.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.UNAVAILABLE);
        assertThat(timeoutError.response().error()).containsIgnoringCase("timed out").doesNotContain(apiKey);

        var emptyResult = service.search("Unknown Road 99999");
        assertThat(emptyResult.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.NOT_FOUND);
        server.verify();

        // Neither failures nor empty NOT_FOUND results are cached
        assertThat(locationCacheRepository.count()).isZero();

        CreditGuard.UsageSnapshot snapshot = creditGuard.getTodayUsage();
        assertThat(snapshot.failedRequests()).isEqualTo(3L);
        assertThat(snapshot.successfulExternalRequests()).isZero();
        assertThat(snapshot.estimatedCreditsUsed()).isEqualTo(3);
    }

    @Test
    void concurrentRequestsAvoidDuplicateCacheEntriesAndBudgetOverconsumption() throws Exception {
        GeoapifyProperties props = enabledProps("concurrency-key");
        props.setProviderDailyLimit(100);
        props.setDailyCreditBudget(3);
        props.setEmergencyReserveCredits(2); // effective budget = min(3, 100-2) = 3

        AtomicInteger externalCallCount = new AtomicInteger();
        RestClient stubClient = RestClient.builder().baseUrl(props.getBaseUrl()).build();
        GeoapifyClient countingClient = new GeoapifyClient(props, stubClient) {
            @Override
            public GeocodeClientResult geocodeAddress(String normalizedAddress) {
                externalCallCount.incrementAndGet();
                return new GeocodeClientResult(
                        true,
                        java.util.Optional.of(new com.carejourney.dto.GeoapifyGeocodeResponse.Feature(
                                new com.carejourney.dto.GeoapifyGeocodeResponse.Properties(
                                        normalizedAddress + " Formatted",
                                        new BigDecimal("28.5400000"),
                                        new BigDecimal("77.2800000"),
                                        "in"
                                ),
                                null
                        )),
                        null
                );
            }
        };

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(countingClient, props, cacheService, creditGuard);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            // 8 concurrent threads querying same normalized address -> 1 cache row, 1 external call
            CountDownLatch sameLatch = new CountDownLatch(1);
            List<Future<GeoapifyGeocodingService.SearchOutcome>> sameFutures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                final String variant = (i % 2 == 0) ? "Mathura Road, New Delhi" : "  mathura   road , new delhi ";
                sameFutures.add(pool.submit(() -> {
                    sameLatch.await(3, TimeUnit.SECONDS);
                    return service.search(variant);
                }));
            }
            sameLatch.countDown();
            for (var f : sameFutures) {
                assertThat(f.get(5, TimeUnit.SECONDS).status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
            }
            assertThat(locationCacheRepository.count()).isEqualTo(1L);
            assertThat(externalCallCount.get()).isEqualTo(1);

            // 6 concurrent threads querying 6 different addresses with 2 credits remaining -> capped strictly at 3 total
            CountDownLatch distinctLatch = new CountDownLatch(1);
            List<Future<GeoapifyGeocodingService.SearchOutcome>> distinctFutures = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                final String addr = "Distinct Concurrent Hospital Street " + i + ", India";
                distinctFutures.add(pool.submit(() -> {
                    distinctLatch.await(3, TimeUnit.SECONDS);
                    return service.search(addr);
                }));
            }
            distinctLatch.countDown();
            for (var f : distinctFutures) {
                f.get(5, TimeUnit.SECONDS);
            }

            CreditGuard.UsageSnapshot snapshot = creditGuard.getTodayUsage();
            assertThat(snapshot.estimatedCreditsUsed()).isEqualTo(3);
            assertThat(externalCallCount.get()).isEqualTo(3);
            assertThat(snapshot.successfulExternalRequests()).isEqualTo(3L);
            assertThat(snapshot.blockedRequests()).isEqualTo(4L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Transactional
    void hospitalPersistsLatitudeLongitudeAndFormattedAddressWithoutBreakingCrud() {
        City city = cityRepository.findBySlug("delhi").orElseThrow();
        Hospital hospital = new Hospital();
        hospital.setName("Geo Location Test Hospital");
        hospital.setSlug("geo-location-test-hospital");
        hospital.setCity(city);
        hospital.setAddress("Mathura Road, New Delhi");
        hospital.setFormattedAddress("Mathura Road, Sarita Vihar, New Delhi 110076, India");
        hospital.setLatitude(new BigDecimal("28.5401234"));
        hospital.setLongitude(new BigDecimal("77.2839876"));
        hospital.setJciAccredited(true);
        hospital.setRating(new BigDecimal("4.80"));
        hospital.setStatus(HospitalStatus.PUBLISHED);

        Hospital saved = hospitalRepository.saveAndFlush(hospital);
        Hospital reloaded = hospitalRepository.findById(Objects.requireNonNull(saved.getId())).orElseThrow();

        assertThat(reloaded.getLatitude()).isEqualByComparingTo("28.5401234");
        assertThat(reloaded.getLongitude()).isEqualByComparingTo("77.2839876");
        assertThat(reloaded.getFormattedAddress()).isEqualTo("Mathura Road, Sarita Vihar, New Delhi 110076, India");
    }

    @Test
    void locationSearchEndpointRequiresAdminAuthentication() throws Exception {
        mockMvc.perform(get("/api/locations/search").param("address", "New Delhi, India"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void authenticatedAdminGetsCleanValidationAndDisabledJsonResponses() throws Exception {
        mockMvc.perform(get("/api/locations/search").param("address", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").isNotEmpty());

        mockMvc.perform(get("/api/locations/search").param("address", "Mathura Road, New Delhi"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void publicHospitalDetailPreservesCentralizedEnquiryWithoutExposingHospitalPrivateContact() throws Exception {
        mockMvc.perform(get("/hospitals/garden-city-medical-center-sample"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Garden City Medical Center (Sample)")))
                .andExpect(content().string(containsString("/quote?hospital=garden-city-medical-center-sample")))
                .andExpect(content().string(not(containsString("intl-bangalore@example.carejourney.in"))))
                .andExpect(content().string(not(containsString("+919800000106"))))
                .andExpect(content().string(not(containsString("Rohan Deshmukh"))));
    }

    @Test
    void multipleSuggestionsFromGeoapifyAreReturnedAndCachedWithoutExtraCredits() {
        GeoapifyProperties props = enabledProps("multi-key");
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String multiJson = """
                {
                  "features": [
                    {
                      "properties": {
                        "formatted": "Apollo Indraprastha, Sarita Vihar, New Delhi 110076, India",
                        "lat": 28.5401234,
                        "lon": 77.2839876
                      }
                    },
                    {
                      "properties": {
                        "formatted": "Mathura Road, Jasola, New Delhi 110025, India",
                        "lat": 28.5380000,
                        "lon": 77.2890000
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo(containsString("limit=5")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(multiJson, MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, props, transactionManager, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyGeocodingService service = new GeoapifyGeocodingService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        var first = service.search("Mathura Road Medical Corridor Delhi");
        var second = service.search("mathura road medical corridor delhi");
        server.verify();

        assertThat(first.status()).isEqualTo(GeoapifyGeocodingService.SearchStatus.FOUND);
        assertThat(first.response().suggestions()).hasSize(2);
        assertThat(second.response().suggestions()).hasSize(2);
        assertThat(second.response().suggestions().get(1).formattedAddress()).contains("Jasola");
        assertThat(creditGuard.getTodayUsage().estimatedCreditsUsed()).isEqualTo(1);
    }

    private static String sampleGeocodeJson(String formatted, double lat, double lon) {
        return """
                {
                  "features": [
                    {
                      "properties": {
                        "formatted": "%s",
                        "lat": %s,
                        "lon": %s
                      },
                      "geometry": {
                        "type": "Point",
                        "coordinates": [%s, %s]
                      }
                    }
                  ]
                }
                """.formatted(formatted, lat, lon, lon, lat);
    }

    private static GeoapifyProperties enabledProps(String apiKey) {
        GeoapifyProperties props = new GeoapifyProperties();
        props.setEnabled(true);
        props.setApiKey(apiKey);
        props.setBaseUrl("https://api.geoapify.com");
        props.setConnectTimeoutMs(2000);
        props.setReadTimeoutMs(3000);
        props.setCacheEnabled(true);
        props.setCacheExpirationHours(168);
        props.setProviderDailyLimit(3000);
        props.setDailyCreditBudget(2500);
        props.setEmergencyReserveCredits(500);
        props.setUsageTimezone("Asia/Kolkata");
        props.setCreditsPerGeocode(1);
        props.setCreditsPerPlaces(1);
        return props;
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void setInstant(Instant instant) {
            this.current.set(instant);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
