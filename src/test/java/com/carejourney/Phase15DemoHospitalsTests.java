package com.carejourney;

import com.carejourney.config.DataInitializer;
import com.carejourney.config.DemoHospitalSeeder;
import com.carejourney.dto.AdminMapHospitalDto;
import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.HospitalRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 15: 25 competition demo hospitals across 5 Indian cities
 * (5 per city), repeatable idempotent seeding preserving existing records,
 * distinct verified coordinates, city & hospital name filtering, Demo vs Geoapify
 * data source separation, and privacy-safe public/admin views.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase15DemoHospitalsTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private DemoHospitalSeeder demoHospitalSeeder;
    @Autowired private DataInitializer dataInitializer;

    @AfterEach
    void cleanupTempRecords() {
        hospitalRepository.findBySlug("phase15-unmapped-temp").ifPresent(hospitalRepository::delete);
    }

    @Test
    void seedsExactlyFiveDemoHospitalsPerCityAndPreservesExistingRecordsIdempotently() {
        assertThat(hospitalRepository.countByDataSource(Hospital.SOURCE_DEMO)).isEqualTo(25);

        List<String> targetCities = List.of("bangalore", "chennai", "delhi", "lucknow", "mumbai");
        for (String citySlug : targetCities) {
            City city = cityRepository.findBySlug(citySlug).orElseThrow();
            assertThat(hospitalRepository.countByCityIdAndDataSource(city.getId(), Hospital.SOURCE_DEMO))
                    .as("DEMO count for city %s", citySlug)
                    .isEqualTo(5);
        }

        // Preserve existing initial sample records
        assertThat(hospitalRepository.findBySlug("indraprastha-care-institute-sample")).isPresent();
        assertThat(hospitalRepository.findBySlug("garden-city-medical-center-sample")).isPresent();

        long totalBefore = hospitalRepository.count();
        int addedOnSecondRun = demoHospitalSeeder.seedDemoHospitals();
        dataInitializer.run();

        assertThat(addedOnSecondRun).isZero();
        assertThat(hospitalRepository.count()).isEqualTo(totalBefore);
        assertThat(hospitalRepository.countByDataSource(Hospital.SOURCE_DEMO)).isEqualTo(25);
    }

    @Test
    void allDemoHospitalsHaveDistinctVerifiedCoordinatesAndNoPrivateDeskContactOrFabricatedMetrics() {
        List<Hospital> demoHospitals = hospitalRepository.findAll().stream()
                .filter(Hospital::isDemoData)
                .toList();

        assertThat(demoHospitals).hasSize(25);
        Set<String> seenCoords = new HashSet<>();

        for (Hospital h : demoHospitals) {
            assertThat(h.getStatus()).isEqualTo(HospitalStatus.PUBLISHED);
            assertThat(h.isSampleData()).isTrue();
            assertThat(h.getDataSource()).isEqualTo(Hospital.SOURCE_DEMO);
            assertThat(h.getDataSource()).doesNotContainIgnoringCase("GEOAPIFY");
            assertThat(h.isMetricsVerified()).isFalse();
            assertThat(h.getDeskEmail()).isNull();
            assertThat(h.getDeskWhatsapp()).isNull();
            assertThat(AdminMapHospitalDto.isValidCoordinatePair(h.getLatitude(), h.getLongitude()))
                    .as("Valid coordinates for %s", h.getName())
                    .isTrue();

            String coordKey = h.getLatitude().stripTrailingZeros().toPlainString()
                    + "," + h.getLongitude().stripTrailingZeros().toPlainString();
            assertThat(seenCoords.add(coordKey))
                    .as("Unique coordinate pair for %s", h.getName())
                    .isTrue();
        }
    }

    @Test
    void cityFilteringShowsFiveDemoHospitalsWithoutCrossCityLeakageAndSupportsNameSearch() throws Exception {
        Map<String, List<String>> expectedByCity = Map.of(
                "bangalore", List.of(
                        "Manipal Hospital — Old Airport Road",
                        "Narayana Health City — Bommasandra",
                        "Aster CMI Hospital — Hebbal"
                ),
                "chennai", List.of(
                        "Apollo Hospitals — Greams Road",
                        "Kauvery Hospital — Alwarpet",
                        "MIOT International — Manapakkam"
                ),
                "delhi", List.of(
                        "All India Institute of Medical Sciences (AIIMS) — Ansari Nagar",
                        "Sir Ganga Ram Hospital — Rajinder Nagar",
                        "BLK-Max Super Speciality Hospital — Pusa Road"
                ),
                "lucknow", List.of(
                        "Medanta Super Speciality Hospital — Sushant Golf City",
                        "SGPGIMS — Raebareli Road",
                        "King George's Medical University (KGMU) — Chowk"
                ),
                "mumbai", List.of(
                        "Kokilaben Dhirubhai Ambani Hospital — Andheri West",
                        "Lilavati Hospital and Research Centre — Bandra West",
                        "Jaslok Hospital and Research Centre — Peddar Road"
                )
        );

        for (var entry : expectedByCity.entrySet()) {
            String citySlug = entry.getKey();
            var result = mockMvc.perform(get("/api/hospitals").param("city", citySlug))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.citySlug").value(citySlug));
            for (String expectedName : entry.getValue()) {
                result.andExpect(jsonPath("$.hospitals[*].name").value(hasItem(expectedName)));
            }
            // Verify zero cross-city leakage
            if (!"mumbai".equals(citySlug)) {
                result.andExpect(jsonPath("$.hospitals[*].name").value(not(hasItem("KEM Hospital — Parel"))));
            }
            if (!"lucknow".equals(citySlug)) {
                result.andExpect(jsonPath("$.hospitals[*].name").value(not(hasItem("SGPGIMS — Raebareli Road"))));
            }
        }

        // Hospital name search inside a city
        mockMvc.perform(get("/api/hospitals")
                        .param("city", "lucknow")
                        .param("q", "SGPGIMS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hospitals.length()").value(1))
                .andExpect(jsonPath("$.hospitals[0].name").value("SGPGIMS — Raebareli Road"))
                .andExpect(jsonPath("$.hospitals[0].dataSource").value(Hospital.SOURCE_DEMO))
                .andExpect(jsonPath("$.hospitals[0].metricsVerified").value(false));
    }

    @Test
    void unmappedHospitalWithoutCoordsStaysNullAndGeoapifyRemainsSeparateFromDemoData() throws Exception {
        City bangalore = cityRepository.findBySlug("bangalore").orElseThrow();
        Hospital tempUnmapped = new Hospital();
        tempUnmapped.setName("Phase15 Unmapped Check Hospital");
        tempUnmapped.setSlug("phase15-unmapped-temp");
        tempUnmapped.setCity(bangalore);
        tempUnmapped.setAddress("Electronic City, Bengaluru");
        tempUnmapped.setStatus(HospitalStatus.PUBLISHED);
        tempUnmapped.setLatitude(null);
        tempUnmapped.setLongitude(null);
        hospitalRepository.saveAndFlush(tempUnmapped);

        mockMvc.perform(get("/api/hospitals")
                        .param("city", "bangalore")
                        .param("q", "Phase15 Unmapped"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hospitals[0].latitude").isEmpty())
                .andExpect(jsonPath("$.hospitals[0].longitude").isEmpty());

        // Discovery endpoint separates verified CareJourney demo records from external Geoapify results
        mockMvc.perform(get("/api/hospitals/discover").param("city", "lucknow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedHospitals[*].dataSource").value(hasItem(Hospital.SOURCE_DEMO)))
                .andExpect(jsonPath("$.externalDisclaimer").value(containsString("not automatically verified")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void publicAndAdminPagesRenderDemoHospitalsCleanly() throws Exception {
        mockMvc.perform(get("/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"finder-hospital-search\"")));

        mockMvc.perform(get("/hospitals/aiims-ansari-nagar-delhi-demo"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("All India Institute of Medical Sciences (AIIMS)")))
                .andExpect(content().string(containsString("Ansari Nagar, Delhi")))
                .andExpect(content().string(containsString("Demo Data")))
                .andExpect(content().string(not(containsString("100 beds"))));

        mockMvc.perform(get("/quote").param("hospital", "kgmu-chowk-lucknow-demo"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("kgmu-chowk-lucknow-demo")));

        mockMvc.perform(get("/admin/hospitals").param("q", "SGPGIMS"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SGPGIMS — Raebareli Road")))
                .andExpect(content().string(containsString("DEMO DATA")));

        mockMvc.perform(get("/admin/map").param("city", "Chennai"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("MIOT International — Manapakkam")));
    }
}
