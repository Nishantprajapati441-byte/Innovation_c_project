package com.carejourney;

import com.carejourney.dto.AdminMapHospitalDto;
import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.PlacesCache;
import com.carejourney.entity.Region;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.PlacesCacheRepository;
import com.carejourney.service.CreditGuard;
import com.carejourney.service.LocationCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Part 5: Admin Map Dashboard (/admin/map), ROLE_ADMIN access control,
 * sidebar navigation, single-query DTO projection, city/status/coordinate/search
 * filters, invalid-coordinate resilience, reused GeoapifyPlacesService + PlacesCache +
 * CreditGuard for admin nearby stays inspection, and strict privacy guarantees.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "carejourney.geoapify.enabled=true",
        "carejourney.geoapify.api-key=part5-secret-api-key",
        "carejourney.geoapify.base-url=http://127.0.0.1:1/disabled-in-tests"
})
class Phase9Part5AdminMapDashboardTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private PlacesCacheRepository placesCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private CreditGuard creditGuard;

    private Long secretPatientId;

    @BeforeEach
    @AfterEach
    void cleanup() {
        hospitalRepository.findBySlug("part5-pub-delhi").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("part5-draft-mumbai").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("part5-nocoords-delhi").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("part5-badcoords-delhi").ifPresent(hospitalRepository::delete);
        if (secretPatientId != null) {
            patientRequestRepository.findById(secretPatientId).ifPresent(patientRequestRepository::delete);
            secretPatientId = null;
        }
        placesCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();
    }

    @Test
    void unauthenticatedAndNonAdminUsersCannotAccessAdminMapOrNearbyStays() throws Exception {
        mockMvc.perform(get("/admin/map"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));

        mockMvc.perform(get("/admin/map/hospitals/1/nearby-stays"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }

    @Test
    @WithMockUser(username = "patient@example.com", roles = "USER")
    void nonAdminAuthenticatedRoleIsForbiddenFromAdminMapAndNearbyStays() throws Exception {
        mockMvc.perform(get("/admin/map"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/map/hospitals/1/nearby-stays"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminSidebarIncludesMapLinkAndAdminMapRendersWithoutLeakingSecretsOrPii() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();
        City mumbai = cityRepository.findBySlug("mumbai").orElseThrow();

        Hospital pubDelhi = saveHospital("Part5 Published Delhi", "part5-pub-delhi", delhi,
                HospitalStatus.PUBLISHED, new BigDecimal("28.5411111"), new BigDecimal("77.2811111"));
        Hospital draftMumbai = saveHospital("Part5 Draft Mumbai", "part5-draft-mumbai", mumbai,
                HospitalStatus.DRAFT, new BigDecimal("19.0511111"), new BigDecimal("72.8311111"));
        saveHospital("Part5 NoCoords Delhi", "part5-nocoords-delhi", delhi,
                HospitalStatus.PUBLISHED, null, null);
        saveHospital("Part5 BadCoords Delhi", "part5-badcoords-delhi", delhi,
                HospitalStatus.DRAFT, new BigDecimal("120.0000000"), new BigDecimal("77.0000000"));

        PatientRequest pr = new PatientRequest();
        pr.setName("Confidential Patient Alpha");
        pr.setContact("secret-patient@example.com");
        pr.setCountry("Kenya");
        pr.setRegion(Region.AFRICA);
        pr.setDays(10);
        pr.setNotes("Confidential medical condition XYZ");
        secretPatientId = patientRequestRepository.saveAndFlush(pr).getId();

        // Sidebar link visible in admin dashboard & hospitals page
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/map")));

        mockMvc.perform(get("/admin/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/map")));

        // /admin/map renders Leaflet, OpenStreetMap attribution, both mapped hospitals, never leaks desk contacts, patient PII, or Geoapify API key
        mockMvc.perform(get("/admin/map"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("admin-hospitals-map")))
                .andExpect(content().string(containsString("leaflet.js")))
                .andExpect(content().string(containsString("admin-map.js")))
                .andExpect(content().string(containsString("Part5 Published Delhi")))
                .andExpect(content().string(containsString("Part5 Draft Mumbai")))
                .andExpect(content().string(containsString("/admin/hospitals/" + pubDelhi.getId() + "/edit")))
                .andExpect(content().string(containsString("/admin/hospitals/" + draftMumbai.getId() + "/edit")))
                .andExpect(content().string(not(containsString("private-desk@part5.in"))))
                .andExpect(content().string(not(containsString("+919876543210"))))
                .andExpect(content().string(not(containsString("Private Desk Manager"))))
                .andExpect(content().string(not(containsString("Confidential Patient Alpha"))))
                .andExpect(content().string(not(containsString("secret-patient@example.com"))))
                .andExpect(content().string(not(containsString("Confidential medical condition XYZ"))))
                .andExpect(content().string(not(containsString("part5-secret-api-key"))));

        // Static JS never calls Geoapify directly or embeds secrets
        mockMvc.perform(get("/js/admin-map.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("OpenStreetMap")))
                .andExpect(content().string(containsString("/admin/map/hospitals/")))
                .andExpect(content().string(not(containsString("api.geoapify.com"))))
                .andExpect(content().string(not(containsString("part5-secret-api-key"))));

        // Repository projection marks out-of-range coordinates as invalid cleanly
        List<AdminMapHospitalDto> projected = hospitalRepository.findAllForAdminMap();
        AdminMapHospitalDto badDto = projected.stream()
                .filter(h -> "part5-badcoords-delhi".equals(h.slug()))
                .findFirst()
                .orElseThrow();
        assertThat(badDto.hasValidCoordinates()).isFalse();
        assertThat(badDto.latitude()).isNull();
        assertThat(badDto.longitude()).isNull();
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminMapCityFirstSearchAndRemovedStatusCoordsFilters() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();
        City mumbai = cityRepository.findBySlug("mumbai").orElseThrow();

        saveHospital("Part5 Published Delhi", "part5-pub-delhi", delhi,
                HospitalStatus.PUBLISHED, new BigDecimal("28.5411111"), new BigDecimal("77.2811111"));
        saveHospital("Part5 Draft Mumbai", "part5-draft-mumbai", mumbai,
                HospitalStatus.DRAFT, new BigDecimal("19.0511111"), new BigDecimal("72.8311111"));
        saveHospital("Part5 NoCoords Delhi", "part5-nocoords-delhi", delhi,
                HospitalStatus.PUBLISHED, null, null);

        // Verify unnecessary Status & Coordinates filters are completely removed from UI
        mockMvc.perform(get("/admin/map"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"am-city-search\"")))
                .andExpect(content().string(containsString("id=\"am-search\"")))
                .andExpect(content().string(not(containsString("id=\"am-status\""))))
                .andExpect(content().string(not(containsString("id=\"am-coords\""))));

        // City-first search by Mumbai shows Mumbai hospitals only
        mockMvc.perform(get("/admin/map").param("city", "Mumbai"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Part5 Draft Mumbai")))
                .andExpect(content().string(not(containsString("Part5 Published Delhi"))))
                .andExpect(content().string(not(containsString("Part5 NoCoords Delhi"))));

        // Search query combined with city search
        mockMvc.perform(get("/admin/map")
                        .param("city", "Delhi")
                        .param("q", "Published Delhi"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Part5 Published Delhi")))
                .andExpect(content().string(not(containsString("Part5 Draft Mumbai"))))
                .andExpect(content().string(not(containsString("Part5 NoCoords Delhi"))));

        // Empty filter match renders clean empty message without error
        mockMvc.perform(get("/admin/map").param("q", "NonExistentHospitalXYZ"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No hospitals match your selected filters.")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminNearbyStaysReusesPlacesCacheAndCreditGuardAndHandlesMissingCoords() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();
        City mumbai = cityRepository.findBySlug("mumbai").orElseThrow();

        Hospital draftMumbai = saveHospital("Part5 Draft Mumbai", "part5-draft-mumbai", mumbai,
                HospitalStatus.DRAFT, new BigDecimal("19.0511111"), new BigDecimal("72.8311111"));
        Hospital noCoords = saveHospital("Part5 NoCoords Delhi", "part5-nocoords-delhi", delhi,
                HospitalStatus.PUBLISHED, null, null);

        // Seed PlacesCache entry for draftMumbai -> admin inspection reuses GeoapifyPlacesService + PlacesCache + CreditGuard
        String summary = LocationCacheService.buildPlacesQuerySummary(
                draftMumbai.getLatitude(), draftMumbai.getLongitude(), 5, 10);
        String key = LocationCacheService.buildPlacesCacheKey(
                draftMumbai.getLatitude(), draftMumbai.getLongitude(), 5, 10);

        PlacesCache entry = new PlacesCache();
        entry.setCacheKey(key);
        entry.setQuerySummary(summary);
        entry.setPayloadJson("""
                [{"name":"Bandra Suites Admin Inspect","categoryCode":"HOTEL","address":"Bandra West, Mumbai","distanceKm":0.55,"latitude":19.0525000,"longitude":72.8325000,"websiteUrl":"https://bandrasuites.example.in"}]
                """);
        entry.setProvider("GEOAPIFY");
        LocalDateTime nowIst = LocalDateTime.now(ZoneId.of("Asia/Kolkata"));
        entry.setCreatedAt(nowIst.minusMinutes(5));
        entry.setExpiresAt(nowIst.plusHours(12));
        placesCacheRepository.saveAndFlush(entry);

        mockMvc.perform(get("/admin/map/hospitals/" + draftMumbai.getId() + "/nearby-stays"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.cached").value(true))
                .andExpect(jsonPath("$.stays[0].name").value("Bandra Suites Admin Inspect"))
                .andExpect(jsonPath("$.stays[0].distanceKm").value(0.55))
                .andExpect(content().string(not(containsString("part5-secret-api-key"))));

        CreditGuard.UsageSnapshot usage = creditGuard.getTodayUsage();
        assertThat(usage.cacheHits()).isEqualTo(1L);
        assertThat(usage.estimatedCreditsUsed()).isZero();

        // Hospital without coordinates returns clean unavailable payload
        mockMvc.perform(get("/admin/map/hospitals/" + noCoords.getId() + "/nearby-stays"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasCoordinates").value(false))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.stays").isEmpty());

        // Unknown hospital returns 404
        mockMvc.perform(get("/admin/map/hospitals/99999999/nearby-stays"))
                .andExpect(status().isNotFound());
    }

    private Hospital saveHospital(
            String name,
            String slug,
            City city,
            HospitalStatus status,
            BigDecimal lat,
            BigDecimal lon) {
        Hospital h = new Hospital();
        h.setName(name);
        h.setSlug(slug);
        h.setCity(city);
        h.setAddress("10 Care Avenue, " + city.getName());
        h.setFormattedAddress("10 Care Avenue, " + city.getName() + ", India");
        h.setLatitude(lat);
        h.setLongitude(lon);
        h.setStatus(status);
        h.setJciAccredited(status == HospitalStatus.PUBLISHED);
        h.setNabhAccredited(true);
        h.setRating(new BigDecimal("4.70"));
        h.setBeds(250);
        h.setDeskContactName("Private Desk Manager");
        h.setDeskEmail("private-desk@part5.in");
        h.setDeskWhatsapp("+919876543210");
        return hospitalRepository.saveAndFlush(h);
    }
}
