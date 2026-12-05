package com.carejourney;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.CitySuggestionDto;
import com.carejourney.dto.DiscoveredHospitalDto;
import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.PatientRequest;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.LocationCacheRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.PlacesCacheRepository;
import com.carejourney.service.CityDiscoveryService;
import com.carejourney.service.CreditGuard;
import com.carejourney.service.GeoapifyClient;
import com.carejourney.service.GeoapifyOperation;
import com.carejourney.service.LocationCacheService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 14: City-First Map Search & Autocomplete (Admin & Public),
 * removal of Status/Coordinates filter dropdowns from Admin Map UI,
 * Geoapify Places hospital discovery with PlacesCache + CreditGuard budget protection,
 * Verified vs External Place Data separation, external preference storage without forwarding,
 * and EN / FR / AR RTL rendering.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "carejourney.geoapify.enabled=true",
        "carejourney.geoapify.api-key=phase14-secret-api-key",
        "carejourney.geoapify.base-url=http://127.0.0.1:1/disabled-in-tests"
})
class Phase14CityMapDiscoveryTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private LocationCacheRepository locationCacheRepository;
    @Autowired private PlacesCacheRepository placesCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    @AfterEach
    void cleanup() {
        hospitalRepository.findBySlug("phase14-lucknow-hosp").ifPresent(hospitalRepository::delete);
        patientRequestRepository.findAll().stream()
                .filter(pr -> pr.getNotes() != null && pr.getNotes().contains("PHASE14-TEST"))
                .forEach(patientRequestRepository::delete);
        placesCacheRepository.deleteAll();
        locationCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();
    }

    @Test
    void publicAndAdminCityAutocompleteWorkWithProperAccessControlAndNoSecrets() throws Exception {
        // Public endpoint accessible without login
        mockMvc.perform(get("/api/public/cities/autocomplete").param("q", "Lucknow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Lucknow"))
                .andExpect(jsonPath("$[0].latitude").isNumber())
                .andExpect(jsonPath("$[0].longitude").isNumber())
                .andExpect(content().string(not(containsString("phase14-secret-api-key"))));

        // Admin autocomplete endpoint requires authentication
        mockMvc.perform(get("/admin/map/cities/autocomplete").param("q", "Lucknow"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminCityAutocompleteAndSearchReturnDynamicCenterBoundsAndHospitals() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();
        Hospital lucknowCoordsHospital = new Hospital();
        lucknowCoordsHospital.setName("Phase14 Near Lucknow Centre");
        lucknowCoordsHospital.setSlug("phase14-lucknow-hosp");
        lucknowCoordsHospital.setCity(delhi);
        lucknowCoordsHospital.setAddress("Gomti Nagar, Lucknow");
        lucknowCoordsHospital.setFormattedAddress("Gomti Nagar, Lucknow, UP");
        lucknowCoordsHospital.setLatitude(new BigDecimal("26.8510000"));
        lucknowCoordsHospital.setLongitude(new BigDecimal("80.9990000"));
        lucknowCoordsHospital.setStatus(HospitalStatus.PUBLISHED);
        hospitalRepository.saveAndFlush(lucknowCoordsHospital);

        mockMvc.perform(get("/admin/map/cities/autocomplete").param("q", "Lucknow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Lucknow"));

        mockMvc.perform(get("/admin/map/search")
                        .param("city", "Lucknow")
                        .param("lat", "26.8467")
                        .param("lon", "80.9462"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hospitals[*].name").value(hasItem("Phase14 Near Lucknow Centre")));

        mockMvc.perform(get("/admin/map/search")
                        .param("city", "Lucknow")
                        .param("lat", "26.8467")
                        .param("lon", "80.9462")
                        .param("q", "Phase14 Near Lucknow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.withCoordsCount").value(1))
                .andExpect(jsonPath("$.hospitals[0].name").value("Phase14 Near Lucknow Centre"))
                .andExpect(content().string(not(containsString("phase14-secret-api-key"))));
    }

    @Test
    void cityDiscoveryPlacesIntegrationHandlesCachingDeduplicationErrorsAndCreditGuard() {
        GeoapifyProperties props = enabledProps("phase14-places-secret", 20, 2);
        props.setProviderDailyLimit(6);
        props.setDailyCreditBudget(5);
        props.setEmergencyReserveCredits(1); // effective daily limit = 4

        assertThat(enabledProps("x", 25, 1).getCreditCostForPlaces(25)).isEqualTo(2);
        assertThat(props.getCreditCostForPlaces(20)).isEqualTo(2);

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String placesJson = """
                {
                  "features": [
                    {
                      "properties": {
                        "place_id": "place-1",
                        "name": "King George Medical University",
                        "formatted": "Shahmina Road, Lucknow, Uttar Pradesh",
                        "city": "Lucknow",
                        "lat": 26.8691,
                        "lon": 80.9163,
                        "distance": 2400,
                        "contact": { "phone": "+91 522 225 7540" },
                        "website": "https://kgmu.org"
                      }
                    },
                    {
                      "properties": {
                        "place_id": "place-1-dup",
                        "name": "King George Medical University",
                        "formatted": "Duplicate Near Same Coord",
                        "lat": 26.86912,
                        "lon": 80.91632
                      }
                    },
                    {
                      "properties": {
                        "place_id": "place-no-coords",
                        "name": "Missing Coordinates Clinic",
                        "formatted": "Lucknow"
                      }
                    },
                    {
                      "properties": {
                        "place_id": "place-2",
                        "name": "Sahara Hospital Lucknow",
                        "formatted": "Viraj Khand, Gomti Nagar, Lucknow",
                        "city": "Lucknow",
                        "lat": 26.8548,
                        "lon": 81.0231
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo(containsString("/v2/places")))
                .andRespond(withSuccess(placesJson, MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("/v2/places")))
                .andRespond(withServerError());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(
                locationCacheRepository, placesCacheRepository, props, transactionManager, objectMapper, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        CityDiscoveryService discoveryService = new CityDiscoveryService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard, cityRepository);

        // 1. Live query -> deduplicated & invalid coords filtered, null preserved when absent
        CityDiscoveryService.HospitalSearchOutcome live = discoveryService.discoverHospitalsNearCity(
                new BigDecimal("26.8467"), new BigDecimal("80.9462"), "Lucknow", 15);
        assertThat(live.available()).isTrue();
        assertThat(live.cached()).isFalse();
        assertThat(live.hospitals()).hasSize(2);
        DiscoveredHospitalDto first = live.hospitals().get(0);
        assertThat(first.name()).isEqualTo("King George Medical University");
        assertThat(first.phone()).isEqualTo("+91 522 225 7540");
        assertThat(first.websiteUrl()).isEqualTo("https://kgmu.org");
        assertThat(first.verifiedByCareJourney()).isFalse();
        assertThat(first.source()).isEqualTo(CityDiscoveryService.SOURCE_EXTERNAL_GEOAPIFY);
        assertThat(first.externalLabel()).contains("Not Verified by CareJourney");

        DiscoveredHospitalDto secondHosp = live.hospitals().get(1);
        assertThat(secondHosp.name()).isEqualTo("Sahara Hospital Lucknow");
        assertThat(secondHosp.phone()).isNull();
        assertThat(secondHosp.websiteUrl()).isNull();

        // 2. Cache hit -> zero additional credits consumed
        CityDiscoveryService.HospitalSearchOutcome cached = discoveryService.discoverHospitalsNearCity(
                new BigDecimal("26.8467"), new BigDecimal("80.9462"), "Lucknow", 15);
        assertThat(cached.available()).isTrue();
        assertThat(cached.cached()).isTrue();
        assertThat(cached.hospitals()).hasSize(2);

        // 3. Upstream error on uncached city (Kanpur) -> consumes 2nd credit batch (4/4 used), no API key leak
        CityDiscoveryService.HospitalSearchOutcome failed = discoveryService.discoverHospitalsNearCity(
                new BigDecimal("26.4499"), new BigDecimal("80.3319"), "Kanpur", 15);
        assertThat(failed.available()).isFalse();
        assertThat(failed.quotaExceeded()).isFalse();
        assertThat(failed.errorMessage()).doesNotContain("phase14-places-secret");

        // 4. Budget exhausted (4/4 used) -> blocked BEFORE HTTP call
        CityDiscoveryService.HospitalSearchOutcome quotaBlocked = discoveryService.discoverHospitalsNearCity(
                new BigDecimal("25.3176"), new BigDecimal("82.9739"), "Varanasi", 15);
        assertThat(quotaBlocked.available()).isFalse();
        assertThat(quotaBlocked.quotaExceeded()).isTrue();

        server.verify();
        var usage = creditGuard.getTodayUsage();
        assertThat(usage.placesCreditsUsed()).isEqualTo(4);
        assertThat(usage.cacheHits()).isEqualTo(1L);
        assertThat(usage.blockedRequests()).isEqualTo(1L);
    }

    @Test
    void cityAutocompleteCachesGeoapifySuggestionsCleanly() {
        GeoapifyProperties props = enabledProps("phase14-ac-secret", 20, 1);
        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo(containsString("/v1/geocode/autocomplete")))
                .andRespond(withSuccess("""
                        {
                          "features": [
                            {
                              "bbox": [80.85, 26.75, 81.05, 26.95],
                              "properties": {
                                "city": "Kanpur",
                                "state": "Uttar Pradesh",
                                "country": "India",
                                "formatted": "Kanpur, Uttar Pradesh, India",
                                "lat": 26.4499,
                                "lon": 80.3319
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(
                locationCacheRepository, placesCacheRepository, props, transactionManager, objectMapper, fixedClock);
        CreditGuard creditGuard = new CreditGuard(dailyUsageRepository, props, transactionManager, fixedClock);
        CityDiscoveryService service = new CityDiscoveryService(
                new GeoapifyClient(props, builder.build()), props, cacheService, creditGuard, cityRepository);

        List<CitySuggestionDto> first = service.autocompleteCities("Kanpur");
        assertThat(first).extracting(CitySuggestionDto::name).contains("Kanpur");
        List<CitySuggestionDto> second = service.autocompleteCities("Kanpur");
        assertThat(second).extracting(CitySuggestionDto::name).contains("Kanpur");

        server.verify();
        assertThat(creditGuard.getTodayUsage().geocodeCreditsUsed()).isEqualTo(1);
        assertThat(creditGuard.getTodayUsage().cacheHits()).isEqualTo(1L);
    }

    @Test
    void publicHospitalsFinderMapDiscoverApiAndMultilingualRtlRenderCleanly() throws Exception {
        mockMvc.perform(get("/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"finder-city-search\"")))
                .andExpect(content().string(containsString("id=\"finder-map-panel\"")))
                .andExpect(content().string(containsString("id=\"finder-external-results\"")))
                .andExpect(content().string(containsString("CareJourney Verified")))
                .andExpect(content().string(not(containsString("phase14-secret-api-key"))));

        mockMvc.perform(get("/hospitals").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rechercher une ville en Inde")));

        mockMvc.perform(get("/hospitals").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("ابحث عن مدينة في الهند")));

        mockMvc.perform(get("/api/hospitals/discover").param("city", "Lucknow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cityName").value("Lucknow"))
                .andExpect(jsonPath("$.cityLatitude").value(26.8467))
                .andExpect(jsonPath("$.externalDisclaimer").value(containsString("not automatically verified")))
                .andExpect(content().string(not(containsString("phase14-secret-api-key"))));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void externalHospitalPreferenceSavesOnPatientRequestWithoutMutatingVerifiedHospitals() throws Exception {
        long initialHospitalCount = hospitalRepository.count();

        mockMvc.perform(get("/quote").param("externalHospital", "King George Medical University (Lucknow)"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"q-external-hospital\"")))
                .andExpect(content().string(containsString("King George Medical University (Lucknow)")));

        mockMvc.perform(multipart("/quote")
                        .with(csrf())
                        .param("name", "Amina Yusuf")
                        .param("contact", "+254700112233")
                        .param("countryCode", "KE")
                        .param("preferredCurrency", "USD")
                        .param("regionCode", "GLOBAL")
                        .param("days", "10")
                        .param("externalHospitalPreference", "King George Medical University (Lucknow)")
                        .param("notes", "PHASE14-TEST external preference only")
                        .param("privacyConsent", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/quote"))
                .andExpect(flash().attribute("quoteSuccess", true));

        // External hospital must NEVER be auto-created as a CareJourney verified Hospital row
        assertThat(hospitalRepository.count()).isEqualTo(initialHospitalCount);

        PatientRequest saved = patientRequestRepository.findAll().stream()
                .filter(pr -> pr.getNotes() != null && pr.getNotes().contains("PHASE14-TEST"))
                .findFirst()
                .orElseThrow();
        assertThat(saved.getExternalHospitalPreference()).isEqualTo("King George Medical University (Lucknow)");

        mockMvc.perform(get("/admin/patients/" + saved.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("King George Medical University (Lucknow)")))
                .andExpect(content().string(containsString("External Place Data")));
    }

    private static GeoapifyProperties enabledProps(String apiKey, int maxResults, int creditsPer20) {
        GeoapifyProperties props = new GeoapifyProperties();
        props.setEnabled(true);
        props.setApiKey(apiKey);
        props.setBaseUrl("https://api.geoapify.com");
        props.setCacheEnabled(true);
        props.setDailyCreditBudget(100);
        props.setEmergencyReserveCredits(10);
        props.setProviderDailyLimit(120);
        props.getPlaces().setEnabled(true);
        props.getPlaces().setMaxResults(maxResults);
        props.getPlaces().setCreditsPer20Results(creditsPer20);
        props.getPlaces().setCacheExpirationHours(24);
        return props;
    }
}
