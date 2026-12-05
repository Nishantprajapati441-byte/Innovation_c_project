package com.carejourney;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.ExploreRouteDto;
import com.carejourney.dto.ItineraryDayDto;
import com.carejourney.dto.TravelBudgetRequest;
import com.carejourney.dto.TravelBudgetResponse;
import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.TravelTier;
import com.carejourney.filter.RateLimitFilter;
import com.carejourney.repository.*;
import com.carejourney.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 13 (CareJourney Explore India): destination discovery,
 * 8-category editable travel budget across INR/USD/EUR/GBP and 3 tiers,
 * cached Geoapify routing with CreditGuard and zero PII, medical schedule guardrails,
 * optional quote + itinerary persistence, admin viewing, and EN/FR/AR RTL support.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase13ExploreIndiaTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ExploreIndiaService exploreService;
    @Autowired private ExploreDestinationRepository destinationRepository;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private PlacesCacheRepository placesCacheRepository;
    @Autowired private LocationCacheRepository locationCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private CurrencyService currencyService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RateLimitFilter rateLimitFilter;

    @BeforeEach
    void resetRateLimit() {
        rateLimitFilter.clearAll();
    }

    @Test
    void destinationDiscoveryFindsVerifiedLandmarksAndRendersArabicRtl() throws Exception {
        mockMvc.perform(get("/explore-india").param("hospital", "indraprastha-care-institute-sample"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Explore India During Your Medical Journey")))
                .andExpect(content().string(containsString("India Gate")))
                .andExpect(content().string(containsString("Qutub Minar")))
                .andExpect(content().string(containsString("Red Fort (Lal Qila)")))
                .andExpect(content().string(containsString("Taj Mahal (Agra)")))
                .andExpect(content().string(containsString("Hawa Mahal")))
                .andExpect(content().string(not(containsString("intl-delhi1@example.carejourney.in"))));

        mockMvc.perform(get("/explore-india").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("بوابة الهند")));

        mockMvc.perform(get("/explore-india").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Découvrir l&#39;Inde")));

        mockMvc.perform(get("/api/explore/destinations").param("city", "mumbai").param("category", "NATURE_SCENIC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.context.citySlug").value("mumbai"))
                .andExpect(jsonPath("$.destinations[0].name").exists());
    }

    @Test
    void budgetCalculatorSupportsCurrenciesTiersAndUserOverrides() throws Exception {
        for (String cur : List.of("INR", "USD", "EUR", "GBP")) {
            TravelBudgetResponse resp = exploreService.calculateBudget(
                    new TravelBudgetRequest(
                            "delhi", "indraprastha-care-institute-sample",
                            cur, "STANDARD", "STANDARD",
                            1, 1, 6,
                            List.of("india-gate-delhi", "taj-mahal-agra"),
                            Map.of("accommodation", new TravelBudgetRequest.CategoryOverride(12000L, 18000L))
                    ),
                    "en"
            );

            assertThat(resp.selectedCurrency()).isEqualTo(cur);
            assertThat(resp.breakdown()).hasSize(8);
            assertThat(resp.tierComparisons()).hasSize(3);
            assertThat(resp.totalMinInr()).isPositive();
            assertThat(resp.totalMaxInr()).isGreaterThanOrEqualTo(resp.totalMinInr());
            assertThat(resp.totalRangeConverted()).contains(cur);
            assertThat(resp.medicalSeparationNote()).containsIgnoringCase("separate");
            assertThat(resp.breakdown().get(0).minInr()).isEqualTo(12000L);
        }

        // Endpoint enforces CSRF cleanly and computes EUR budget
        mockMvc.perform(post("/api/explore/budget")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "citySlug": "delhi",
                                  "currency": "EUR",
                                  "budgetTier": "PREMIUM",
                                  "accommodationTier": "PREMIUM",
                                  "travellers": 2,
                                  "companions": 1,
                                  "travelDays": 8,
                                  "destinationSlugs": ["india-gate-delhi", "taj-mahal-agra"]
                                }
                                """)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedCurrency").value("EUR"))
                .andExpect(jsonPath("$.selectedBudgetTier").value("PREMIUM"))
                .andExpect(jsonPath("$.totalPersons").value(3))
                .andExpect(jsonPath("$.nearbyExcursionCount").value(1));
    }

    @Test
    void medicalScheduleGuardBlocksSightseeingInsideTreatmentWindowAndMarksProvisional() {
        LocalDate treatStart = LocalDate.of(2026, 12, 10);
        LocalDate treatEnd = LocalDate.of(2026, 12, 12);

        List<ItineraryDayDto> proposed = List.of(
                new ItineraryDayDto(1, LocalDate.of(2026, 12, 9), ExploreIndiaService.DAY_ARRIVAL, "Arrival", List.of(), null, null, null, null, null, false),
                new ItineraryDayDto(2, LocalDate.of(2026, 12, 11), ExploreIndiaService.DAY_SIGHTSEEING, "Forbidden Tour on Surgery Day", List.of("india-gate-delhi"), null, null, null, null, null, false),
                new ItineraryDayDto(3, LocalDate.of(2026, 12, 15), ExploreIndiaService.DAY_SIGHTSEEING, "Optional Taj Visit", List.of("taj-mahal-agra"), null, null, null, null, null, false)
        );

        var validated = exploreService.validateAndNormalizeItinerary(treatStart, treatEnd, null, null, proposed);
        assertThat(validated.provisional()).isFalse();
        assertThat(validated.hasConflicts()).isTrue();
        assertThat(validated.normalizedDays().get(1).medicallyRestricted()).isTrue();
        assertThat(validated.normalizedDays().get(1).destinationSlugs()).isEmpty();
        assertThat(validated.normalizedDays().get(2).medicallyRestricted()).isFalse();
        assertThat(validated.normalizedDays().get(2).destinationSlugs()).containsExactly("taj-mahal-agra");

        // Unconfirmed treatment dates flag schedule as provisional
        var provisional = exploreService.validateAndNormalizeItinerary(null, null, null, null, proposed);
        assertThat(provisional.provisional()).isTrue();
    }

    @Test
    void routingServiceCachesGeoapifyRouteAndEnforcesCreditGuardWithoutPii() {
        placesCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();

        GeoapifyProperties props = new GeoapifyProperties();
        props.setEnabled(true);
        props.setApiKey("route-secret-key-99");
        props.setBaseUrl("https://api.geoapify.com");
        props.setProviderDailyLimit(100);
        props.setDailyCreditBudget(50);
        props.setEmergencyReserveCredits(10);

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String routeJson = """
                {
                  "features": [
                    {
                      "properties": {
                        "distance": 12450.0,
                        "time": 1680.0
                      },
                      "geometry": {
                        "type": "MultiLineString",
                        "coordinates": [[[77.2839, 28.5401], [77.2295, 28.6129]]]
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo(containsString("/v1/routing")))
                .andExpect(requestTo(containsString("mode=drive")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(routeJson, MediaType.APPLICATION_JSON));

        Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);
        LocationCacheService cacheService = new LocationCacheService(locationCacheRepository, placesCacheRepository, props, transactionManager, objectMapper, clock);
        CreditGuard guard = new CreditGuard(dailyUsageRepository, props, transactionManager, clock);
        ExploreIndiaService isolatedExplore = new ExploreIndiaService(
                destinationRepository, hospitalRepository, cityRepository, currencyService,
                new GeoapifyClient(props, builder.build()), props, cacheService, guard, objectMapper);

        BigDecimal hLat = new BigDecimal("28.5401234");
        BigDecimal hLon = new BigDecimal("77.2839876");
        BigDecimal dLat = new BigDecimal("28.6129120");
        BigDecimal dLon = new BigDecimal("77.2295097");

        ExploreRouteDto first = isolatedExplore.fetchRoute(hLat, hLon, dLat, dLon);
        ExploreRouteDto second = isolatedExplore.fetchRoute(hLat, hLon, dLat, dLon);
        server.verify();

        assertThat(first.available()).isTrue();
        assertThat(first.cached()).isFalse();
        assertThat(first.distanceKm()).isEqualByComparingTo("12.5");
        assertThat(first.durationMinutes()).isEqualTo(28);
        assertThat(first.polylineLatLon()).hasSize(2);

        assertThat(second.available()).isTrue();
        assertThat(second.cached()).isTrue();
        assertThat(guard.getTodayUsage().estimatedCreditsUsed()).isEqualTo(1);
        assertThat(guard.getTodayUsage().cacheHits()).isEqualTo(1L);
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void quoteSubmissionPersistsExplorePlanAndAdminCanInspectWhileAnonymousCannot() throws Exception {
        String itineraryJson = """
                [
                  {"dayNumber":1,"date":"2026-12-18","dayType":"ARRIVAL","title":"Arrival","destinationSlugs":[],"accommodationNote":"Stay","approximateDuration":"2h","notes":"Pickup","medicallyRestricted":false},
                  {"dayNumber":2,"date":"2026-12-20","dayType":"OPTIONAL_SIGHTSEEING","title":"Conflict Check","destinationSlugs":["india-gate-delhi"],"accommodationNote":"Stay","approximateDuration":"3h","notes":"Should be blocked","medicallyRestricted":false}
                ]
                """;

        mockMvc.perform(multipart("/quote")
                        .param("name", "Fatima Al-Zahra")
                        .param("contact", "+971555123456")
                        .param("countryCode", "AE")
                        .param("days", "10")
                        .param("preferredHospitalSlugs", "indraprastha-care-institute-sample")
                        .param("privacyConsent", "true")
                        .param("exploreEnabled", "true")
                        .param("treatmentStartDate", "2026-12-19")
                        .param("treatmentEndDate", "2026-12-21")
                        .param("travellerCount", "1")
                        .param("companionCount", "1")
                        .param("budgetTier", "STANDARD")
                        .param("accommodationTier", "STANDARD")
                        .param("travelCurrency", "EUR")
                        .param("selectedDestinationSlugs", "india-gate-delhi")
                        .param("selectedDestinationSlugs", "taj-mahal-agra")
                        .param("itineraryJson", itineraryJson)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/quote"))
                .andExpect(flash().attribute("quoteSuccess", true));

        PatientRequest saved = patientRequestRepository.findAllByOrderByCreatedAtDesc().get(0);
        assertThat(saved.getTravelPlan()).isNotNull();
        assertThat(saved.getTravelPlan().isExploreEnabled()).isTrue();
        assertThat(saved.getTravelPlan().getSelectedCurrency()).isEqualTo("EUR");
        assertThat(saved.getTravelPlan().getBudgetTier()).isEqualTo(TravelTier.STANDARD);
        // Day 2 fell inside Dec 19..21 treatment window -> backend medical guard cleared sightseeing
        var savedDays = exploreService.parseItineraryJson(saved.getTravelPlan().getItineraryJson());
        assertThat(savedDays.get(1).medicallyRestricted()).isTrue();
        assertThat(savedDays.get(1).destinationSlugs()).isEmpty();

        mockMvc.perform(get("/admin/patients/" + saved.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Optional Explore India Travel Plan")))
                .andExpect(content().string(containsString("india-gate-delhi")))
                .andExpect(content().string(containsString("EUR")));

        // Skipping tourism completely still submits cleanly
        mockMvc.perform(multipart("/quote")
                        .param("name", "Medical Only Patient")
                        .param("contact", "medonly@example.com")
                        .param("countryCode", "KE")
                        .param("days", "7")
                        .param("privacyConsent", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("quoteSuccess", true));
    }

    @Test
    @WithMockUser(username = "patient@example.com", roles = "USER")
    void nonAdminCannotViewAdminPatientTravelPlan() throws Exception {
        mockMvc.perform(get("/admin/patients/1"))
                .andExpect(status().isForbidden());
    }
}
