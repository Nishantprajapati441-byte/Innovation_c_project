package com.carejourney;

import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.LocationCache;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.GeoapifyDailyUsageRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.LocationCacheRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Part 3C: Admin hospital location picker fragment & JS, ROLE_ADMIN
 * enforcement on /api/locations/search, coordinate range/pair validation,
 * persistence & edit pre-fill, manual coordinate preservation, zero API key
 * exposure, and compatibility with hospitals lacking coordinates.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "carejourney.upload-dir=target/test-uploads",
        "carejourney.geoapify.enabled=true",
        "carejourney.geoapify.api-key=never-leak-this-secret-key",
        "carejourney.geoapify.base-url=http://127.0.0.1:1/disabled-in-tests"
})
class Phase9Part3CAdminLocationPickerTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private LocationCacheRepository locationCacheRepository;
    @Autowired private GeoapifyDailyUsageRepository dailyUsageRepository;
    @Autowired private CreditGuard creditGuard;

    @BeforeEach
    @AfterEach
    void clearGeoState() {
        hospitalRepository.findBySlug("saket-heart-institute").ifPresent(hospitalRepository::delete);
        hospitalRepository.findBySlug("no-coords-test-hospital").ifPresent(hospitalRepository::delete);
        locationCacheRepository.deleteAll();
        dailyUsageRepository.deleteAll();
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminCanAccessLocationPickerAndApiKeyIsNeverExposedToBrowser() throws Exception {
        mockMvc.perform(get("/admin/hospitals/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("admin-location-picker")))
                .andExpect(content().string(containsString("lp-search-input")))
                .andExpect(content().string(containsString("lp-map")))
                .andExpect(content().string(containsString("admin-location-picker.js")))
                .andExpect(content().string(containsString("leaflet.js")))
                .andExpect(content().string(not(containsString("never-leak-this-secret-key"))));

        mockMvc.perform(get("/js/admin-location-picker.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/locations/search")))
                .andExpect(content().string(not(containsString("api.geoapify.com"))))
                .andExpect(content().string(not(containsString("never-leak-this-secret-key"))));
    }

    @Test
    @WithMockUser(username = "patient@example.com", roles = "USER")
    void nonAdminAuthenticatedRoleIsForbiddenFromLocationSearchAndWizard() throws Exception {
        mockMvc.perform(get("/api/locations/search").param("address", "New Delhi, India"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/hospitals/new"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedVisitorCannotAccessLocationSearch() throws Exception {
        mockMvc.perform(get("/api/locations/search").param("address", "New Delhi, India"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void selectingCachedResultEndpointWorksAndPersistsHospitalLocationAndLoadsInEditMode() throws Exception {
        // Seed cache entry for normalized query so /api/locations/search resolves through GeoapifyGeocodingService -> LocationCache + CreditGuard
        String query = "Saket District Centre, New Delhi";
        LocationCache cache = new LocationCache();
        cache.setNormalizedQuery(query);
        cache.setCacheKey(LocationCacheService.buildCacheKey(query));
        cache.setFormattedAddress("Saket District Centre, New Delhi, Delhi 110017, India");
        cache.setLatitude(new BigDecimal("28.5284100"));
        cache.setLongitude(new BigDecimal("77.2190200"));
        cache.setProvider("GEOAPIFY");
        cache.setCreatedAt(LocalDateTime.now().minusMinutes(5));
        cache.setExpiresAt(LocalDateTime.now().plusHours(24));
        locationCacheRepository.saveAndFlush(cache);

        mockMvc.perform(get("/api/locations/search").param("address", query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.formattedAddress").value("Saket District Centre, New Delhi, Delhi 110017, India"))
                .andExpect(jsonPath("$.latitude").value(28.52841))
                .andExpect(jsonPath("$.longitude").value(77.21902))
                .andExpect(content().string(not(containsString("never-leak-this-secret-key"))));

        // CreditGuard recorded a cache hit without consuming external credits
        var usage = creditGuard.getTodayUsage();
        assertThat(usage.cacheHits()).isEqualTo(1L);
        assertThat(usage.estimatedCreditsUsed()).isZero();

        City delhi = cityRepository.findBySlug("delhi").orElseThrow();

        // Save hospital with manually fine-tuned marker coordinates; must not be overwritten
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Saket Heart Institute")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", query)
                        .param("formattedAddress", "Saket District Centre, New Delhi, Delhi 110017, India")
                        .param("latitude", "28.5290001")
                        .param("longitude", "77.2195002")
                        .param("status", "PUBLISHED")
                        .param("rating", "4.7")
                        .param("beds", "220")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        Hospital saved = hospitalRepository.findBySlug("saket-heart-institute").orElseThrow();
        assertThat(saved.getFormattedAddress()).isEqualTo("Saket District Centre, New Delhi, Delhi 110017, India");
        assertThat(saved.getLatitude()).isEqualByComparingTo("28.5290001");
        assertThat(saved.getLongitude()).isEqualByComparingTo("77.2195002");

        // Edit page pre-fills saved formattedAddress, latitude, and longitude
        mockMvc.perform(get("/admin/hospitals/" + saved.getId() + "/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("28.5290001")))
                .andExpect(content().string(containsString("77.2195002")))
                .andExpect(content().string(containsString("Saket District Centre, New Delhi, Delhi 110017, India")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void invalidOrIncompleteCoordinatesAreRejectedAndExistingHospitalsWithoutCoordinatesStillSave() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();

        // Latitude out of bounds (> 90)
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Bad Lat Hospital")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", "Delhi Street 1")
                        .param("latitude", "95.5")
                        .param("longitude", "77.2")
                        .param("status", "DRAFT")
                        .param("rating", "4.2")
                        .param("beds", "100")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/hospital-wizard"))
                .andExpect(content().string(containsString("Latitude must be between -90 and 90")));

        // Longitude out of bounds (< -180)
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Bad Lon Hospital")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", "Delhi Street 2")
                        .param("latitude", "28.5")
                        .param("longitude", "-181.2")
                        .param("status", "DRAFT")
                        .param("rating", "4.2")
                        .param("beds", "100")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/hospital-wizard"))
                .andExpect(content().string(containsString("Longitude must be between -180 and 180")));

        // Latitude without longitude rejected cleanly
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Half Coord Hospital")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", "Delhi Street 3")
                        .param("latitude", "28.5")
                        .param("status", "DRAFT")
                        .param("rating", "4.2")
                        .param("beds", "100")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/hospital-wizard"))
                .andExpect(content().string(containsString("Both latitude and longitude must be provided together")));

        assertThat(hospitalRepository.findBySlug("bad-lat-hospital")).isEmpty();
        assertThat(hospitalRepository.findBySlug("bad-lon-hospital")).isEmpty();
        assertThat(hospitalRepository.findBySlug("half-coord-hospital")).isEmpty();

        // Create and edit a hospital without coordinates -> continues working seamlessly
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "No Coords Test Hospital")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", "Connaught Place, New Delhi")
                        .param("status", HospitalStatus.PUBLISHED.name())
                        .param("rating", "4.4")
                        .param("beds", "180")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        Hospital existingNoCoords = hospitalRepository.findBySlug("no-coords-test-hospital").orElseThrow();
        assertThat(existingNoCoords.getLatitude()).isNull();
        assertThat(existingNoCoords.getLongitude()).isNull();

        mockMvc.perform(get("/admin/hospitals/" + existingNoCoords.getId() + "/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No Coords Test Hospital")));

        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("id", String.valueOf(existingNoCoords.getId()))
                        .param("name", existingNoCoords.getName())
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("address", existingNoCoords.getAddress())
                        .param("status", HospitalStatus.PUBLISHED.name())
                        .param("rating", "4.5")
                        .param("beds", "200")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        Hospital reloaded = hospitalRepository.findById(existingNoCoords.getId()).orElseThrow();
        assertThat(reloaded.getLatitude()).isNull();
        assertThat(reloaded.getLongitude()).isNull();
        assertThat(reloaded.getBeds()).isEqualTo(200);
    }
}
