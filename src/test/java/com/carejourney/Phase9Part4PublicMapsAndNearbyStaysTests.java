package com.carejourney;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.NearbyStaysResponse;
import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.PlacesCache;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.LocationCacheRepository;
import com.carejourney.repository.PlacesCacheRepository;
import com.carejourney.service.CreditGuard;
import com.carejourney.service.GeoapifyClient;
import com.carejourney.service.GeoapifyOperation;
import com.carejourney.service.GeoapifyPlacesService;
import com.carejourney.service.LocationCacheService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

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
 * Verifies Part 4: public hospital detail map (with/without coordinates),
 * optional hospital listing map, Geoapify Places nearby stays backend service,
 * operation-specific credit costing, PlacesCache + CreditGuard enforcement,
 * EN/FR/AR RTL rendering, zero API key exposure, and centralized enquiry ownership.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "carejourney.geoapify.enabled=true",
        "carejourney.geoapify.api-key=part4-secret-api-key",
        "carejourney.geoapify.base-url=http://127.0.0.1:1/disabled-in-tests"
})
class Phase9Part4PublicMapsAndNearbyStaysTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private LocationCacheRepository locationCacheRepository;
    @Autowired private PlacesCacheRepository placesCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    @AfterEach
    void cleanup() {
        hospitalRepository.findBySlug("mapped-delhi-hospital").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("unmapped-delhi-hospital").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("draft-hidden-hospital").ifPresent(hospitalRepository::delete);
        placesCacheRepository.deleteAll();
        locationCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();
    }

    @Test
    void hospitalDetailRendersLeafletMapWhenCoordinatesPresentAndFallbackWhenMissingAndExposesNoSecretKey() throws Exception {
        Hospital mapped = saveHospital("Mapped Delhi Hospital", "mapped-delhi-hospital",
                HospitalStatus.PUBLISHED, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));
        saveHospital("Unmapped Delhi Hospital", "unmapped-delhi-hospital",
                HospitalStatus.PUBLISHED, null, null);

        // 1. Mapped hospital detail shows Leaflet map, coordinates, popup metadata, nearby stays section, no API key & no private desk info
        mockMvc.perform(get("/hospitals/" + mapped.getSlug()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("hospital-detail-map")))
                .andExpect(content().string(containsString("28.5401234")))
                .andExpect(content().string(containsString("77.2839876")))
                .andExpect(content().string(containsString("nearby-stays-card")))
                .andExpect(content().string(containsString("hospital-detail-map.js")))
                .andExpect(content().string(containsString("/quote?hospital=" + mapped.getSlug())))
                .andExpect(content().string(not(containsString("hospital-map-fallback"))))
                .andExpect(content().string(not(containsString("part4-secret-api-key"))))
                .andExpect(content().string(not(containsString("private-desk@mapped-hospital.in"))))
                .andExpect(content().string(not(containsString("+919999888777"))));

        // 2. Unmapped hospital shows clean fallback without broken empty Leaflet container & endpoint stays offline
        mockMvc.perform(get("/hospitals/unmapped-delhi-hospital"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("hospital-map-fallback")))
                .andExpect(content().string(not(containsString("id=\"hospital-detail-map\""))))
                .andExpect(content().string(not(containsString("part4-secret-api-key"))));

        mockMvc.perform(get("/api/hospitals/unmapped-delhi-hospital/nearby-stays"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasCoordinates").value(false))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.stays").isEmpty());

        // 3. Static JS never exposes API key or calls Geoapify directly
        mockMvc.perform(get("/js/hospital-detail-map.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("api.geoapify.com"))))
                .andExpect(content().string(not(containsString("part4-secret-api-key"))));
    }

    @Test
    void publicHospitalListingSupportsMapViewAndExposesPublicCoordinatesAcrossEnFrAr() throws Exception {
        saveHospital("Mapped Delhi Hospital", "mapped-delhi-hospital",
                HospitalStatus.PUBLISHED, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));

        mockMvc.perform(get("/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("finder-map-toggle")))
                .andExpect(content().string(containsString("finder-map-panel")))
                .andExpect(content().string(containsString("Show Map View")))
                .andExpect(content().string(not(containsString("part4-secret-api-key"))));

        mockMvc.perform(get("/api/hospitals").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hospitals[?(@.slug=='mapped-delhi-hospital')].latitude").isNotEmpty())
                .andExpect(jsonPath("$.hospitals[?(@.slug=='mapped-delhi-hospital')].longitude").isNotEmpty());

        // French & Arabic RTL rendering on both /hospitals and /hospitals/{slug}
        mockMvc.perform(get("/hospitals").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Afficher la carte")));

        mockMvc.perform(get("/hospitals").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("عرض الخريطة")));

        mockMvc.perform(get("/hospitals/mapped-delhi-hospital").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hébergements à proximité")));

        mockMvc.perform(get("/hospitals/mapped-delhi-hospital").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("أماكن الإقامة القريبة")));
    }

    @Test
    void draftHospitalsCannotBeQueriedViaNearbyStaysEndpoint() throws Exception {
        saveHospital("Draft Hidden Hospital", "draft-hidden-hospital",
                HospitalStatus.DRAFT, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));

        mockMvc.perform(get("/api/hospitals/draft-hidden-hospital/nearby-stays"))
                .andExpect(status().isNotFound());
    }

    @Test
    void placesServiceHandlesValidResultsCacheHitMissEmptyAndSanitizesWebsites() throws Exception {
        Hospital mapped = saveHospital("Mapped Delhi Hospital", "mapped-delhi-hospital",
                HospitalStatus.PUBLISHED, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));

        GeoapifyProperties props = enabledPlacesProps("places-secret-key", 10, 1);
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String placesJson = """
                {
                  "features": [
                    {
                      "properties": {
                        "name": "Far Comfort Hotel",
                        "formatted": "Far Road, New Delhi, India",
                        "lat": 28.5550000,
                        "lon": 77.2950000,
                        "distance": 1850,
                        "categories": ["accommodation.hotel"],
                        "website": "javascript:alert(1)"
                      }
                    },
                    {
                      "properties": {
                        "name": "Near Medical Suites",
                        "formatted": "Mathura Road, New Delhi, India",
                        "lat": 28.5420000,
                        "lon": 77.2850000,
                        "distance": 420,
                        "categories": ["accommodation.apartment"],
                        "website": "https://nearsuites.example.in"
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo(containsString("/v2/places?")))
                .andExpect(requestTo(containsString("filter=circle%3A77.2839876%2C28.5401234%2C5000")))
                .andExpect(requestTo(containsString("limit=10")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(placesJson, MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(
                locationCacheRepository, placesCacheRepository, props, transactionManager, objectMapper, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyPlacesService placesService = new GeoapifyPlacesService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        // Cache MISS -> calls Geoapify Places once
        NearbyStaysResponse first = placesService.findNearbyStays(mapped, null);
        // Cache HIT -> identical radius served from PlacesCache without extra API call
        NearbyStaysResponse second = placesService.findNearbyStays(mapped, 5);
        server.verify();

        assertThat(first.available()).isTrue();
        assertThat(first.cached()).isFalse();
        assertThat(first.stays()).hasSize(2);
        // Sorted closest-first; javascript: URL stripped cleanly; https URL preserved
        assertThat(first.stays().get(0).name()).isEqualTo("Near Medical Suites");
        assertThat(first.stays().get(0).categoryCode()).isEqualTo("SERVICED_APARTMENT");
        assertThat(first.stays().get(0).distanceKm()).isEqualTo(0.42);
        assertThat(first.stays().get(0).websiteUrl()).isEqualTo("https://nearsuites.example.in");
        assertThat(first.stays().get(1).websiteUrl()).isNull();

        assertThat(second.available()).isTrue();
        assertThat(second.cached()).isTrue();
        assertThat(second.stays()).hasSize(2);
        assertThat(placesCacheRepository.count()).isEqualTo(1L);

        CreditGuard.UsageSnapshot usage = creditGuard.getTodayUsage();
        assertThat(usage.successfulExternalRequests()).isEqualTo(1L);
        assertThat(usage.cacheHits()).isEqualTo(1L);
        assertThat(usage.placesCreditsUsed()).isEqualTo(1);
        assertThat(usage.geocodeCreditsUsed()).isZero();
    }

    @Test
    void placesServiceHandlesEmptyFailuresTimeoutsAndOperationSpecificCreditBudget() {
        Hospital mapped = saveHospital("Mapped Delhi Hospital", "mapped-delhi-hospital",
                HospitalStatus.PUBLISHED, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));

        // Configure maxResults = 25 -> ceil(25/20) = 2 credits per Places request (distinct from 1 credit Geocode)
        GeoapifyProperties props = enabledPlacesProps("places-secret-key", 25, 1);
        props.setProviderDailyLimit(6);
        props.setDailyCreditBudget(5);
        props.setEmergencyReserveCredits(1); // effective budget = 5
        assertThat(props.getCreditCost(GeoapifyOperation.GEOCODE)).isEqualTo(1);
        assertThat(props.getCreditCost(GeoapifyOperation.PLACES)).isEqualTo(2);

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(containsString("/v2/places")))
                .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/v2/places")))
                .andRespond(request -> {
                    throw new ResourceAccessException(
                            "Timeout for https://api.geoapify.com/v2/places?apiKey=places-secret-key",
                            new SocketTimeoutException("Read timed out"));
                });

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-04T11:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(
                locationCacheRepository, placesCacheRepository, props, transactionManager, objectMapper, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        GeoapifyPlacesService placesService = new GeoapifyPlacesService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard);

        // Call 1 (2km): empty -> costs 2 credits, succeeds cleanly, not cached as stays
        NearbyStaysResponse empty = placesService.findNearbyStays(mapped, 2);
        assertThat(empty.available()).isTrue();
        assertThat(empty.stays()).isEmpty();
        assertThat(empty.message()).contains("No accommodation found");

        // Call 2 (5km): timeout -> costs 2 credits (4/5 used), friendly error without API key
        NearbyStaysResponse timedOut = placesService.findNearbyStays(mapped, 5);
        assertThat(timedOut.available()).isFalse();
        assertThat(timedOut.message()).containsIgnoringCase("timed out").doesNotContain("places-secret-key");

        // Call 3 (10km): needs 2 credits when only 1/5 remains -> BLOCKED by CreditGuard before HTTP call!
        NearbyStaysResponse blocked = placesService.findNearbyStays(mapped, 10);
        assertThat(blocked.available()).isFalse();
        assertThat(blocked.message()).containsIgnoringCase("limit reached");
        server.verify();

        var usage = creditGuard.getTodayUsage();
        assertThat(usage.placesCreditsUsed()).isEqualTo(4);
        assertThat(usage.successfulExternalRequests()).isEqualTo(1L);
        assertThat(usage.failedRequests()).isEqualTo(1L);
        assertThat(usage.blockedRequests()).isEqualTo(1L);
        assertThat(placesCacheRepository.count()).isZero();
    }

    @Test
    void nearbyStaysEndpointServesPreCachedResultsEndToEnd() throws Exception {
        Hospital mapped = saveHospital("Mapped Delhi Hospital", "mapped-delhi-hospital",
                HospitalStatus.PUBLISHED, new BigDecimal("28.5401234"), new BigDecimal("77.2839876"));

        String summary = LocationCacheService.buildPlacesQuerySummary(mapped.getLatitude(), mapped.getLongitude(), 5, 10);
        String key = LocationCacheService.buildPlacesCacheKey(mapped.getLatitude(), mapped.getLongitude(), 5, 10);

        PlacesCache entry = new PlacesCache();
        entry.setCacheKey(key);
        entry.setQuerySummary(summary);
        entry.setPayloadJson("""
                [{"name":"Apollo Guest House","categoryCode":"GUEST_HOUSE","address":"Sarita Vihar, Delhi","distanceKm":0.65,"latitude":28.5410000,"longitude":77.2845000,"websiteUrl":"https://apolloguest.example.in"}]
                """);
        entry.setProvider("GEOAPIFY");
        LocalDateTime nowIst = LocalDateTime.now(java.time.ZoneId.of("Asia/Kolkata"));
        entry.setCreatedAt(nowIst.minusMinutes(10));
        entry.setExpiresAt(nowIst.plusHours(12));
        placesCacheRepository.saveAndFlush(entry);

        mockMvc.perform(get("/api/hospitals/mapped-delhi-hospital/nearby-stays"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.cached").value(true))
                .andExpect(jsonPath("$.stays[0].name").value("Apollo Guest House"))
                .andExpect(jsonPath("$.stays[0].distanceKm").value(0.65))
                .andExpect(jsonPath("$.stays[0].websiteUrl").value("https://apolloguest.example.in"))
                .andExpect(content().string(not(containsString("part4-secret-api-key"))));
    }

    private Hospital saveHospital(
            String name, String slug, HospitalStatus status, BigDecimal lat, BigDecimal lon) {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();
        Hospital h = new Hospital();
        h.setName(name);
        h.setSlug(slug);
        h.setCity(delhi);
        h.setAddress("Sarita Vihar Road, New Delhi");
        h.setFormattedAddress("Sarita Vihar Road, New Delhi 110076, India");
        h.setLatitude(lat);
        h.setLongitude(lon);
        h.setStatus(status);
        h.setJciAccredited(true);
        h.setRating(new BigDecimal("4.80"));
        h.setBeds(300);
        h.setDeskEmail("private-desk@mapped-hospital.in");
        h.setDeskWhatsapp("+919999888777");
        return hospitalRepository.saveAndFlush(h);
    }

    private static GeoapifyProperties enabledPlacesProps(String apiKey, int maxResults, int creditsPer20) {
        GeoapifyProperties props = new GeoapifyProperties();
        props.setEnabled(true);
        props.setApiKey(apiKey);
        props.setBaseUrl("https://api.geoapify.com");
        props.setCacheEnabled(true);
        props.getPlaces().setEnabled(true);
        props.getPlaces().setDefaultRadiusKm(5);
        props.getPlaces().setMaxResults(maxResults);
        props.getPlaces().setCacheExpirationHours(24);
        props.getPlaces().setCreditsPer20Results(creditsPer20);
        return props;
    }
}
