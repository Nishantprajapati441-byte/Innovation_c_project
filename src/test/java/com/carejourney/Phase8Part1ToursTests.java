package com.carejourney;

import com.carejourney.entity.City;
import com.carejourney.repository.AdminAuditLogRepository;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.CityTourRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Change Request 3 Part 1: /admin/tours CRUD, /admin/cities/{id} tours section,
 * protected city deletion, active-only public tourism & /api/addons sync, audit logging, and RTL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase8Part1ToursTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private CityRepository cityRepository;
    @Autowired private CityTourRepository cityTourRepository;
    @Autowired private AdminAuditLogRepository auditLogRepository;

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminTourCrudSyncsPublicTourismAndQuoteAddonsAndLogsAudit() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();

        // 1. Add active Delhi tour from /admin/tours
        mockMvc.perform(post("/admin/tours/save")
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("name", "Akshardham Evening Boat Ride")
                        .param("type", "IN_CITY")
                        .param("recoveryLevel", "LIGHT")
                        .param("priceInr", "3100")
                        .param("description", "Gentle illuminated river cruise")
                        .param("duration", "3 hours")
                        .param("active", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/tours"));

        var savedTour = cityTourRepository.findByCityIdOrderByTypeAscPriceInrAsc(delhi.getId()).stream()
                .filter(t -> "Akshardham Evening Boat Ride".equals(t.getName()))
                .findFirst()
                .orElseThrow();

        // Public /api/hospitals & /api/addons immediately see the new active tour
        mockMvc.perform(get("/api/hospitals").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tourism.inCityTours[*].name", hasItem("Akshardham Evening Boat Ride")));

        mockMvc.perform(get("/api/addons").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Akshardham Evening Boat Ride")));

        // 2. Edit price, type, and verify public update
        mockMvc.perform(post("/admin/tours/save")
                        .param("id", String.valueOf(savedTour.getId()))
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("name", "Akshardham Evening Boat Ride")
                        .param("type", "OUT_OF_CITY")
                        .param("recoveryLevel", "MODERATE")
                        .param("priceInr", "4900")
                        .param("description", "Extended outskirt transfer")
                        .param("duration", "5 hours")
                        .param("active", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/api/hospitals").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tourism.outOfCityTours[*].name", hasItem("Akshardham Evening Boat Ride")));

        // 3. Deactivate hides it publicly, and delete removes it from public tourism & addons
        mockMvc.perform(post("/admin/tours/save")
                        .param("id", String.valueOf(savedTour.getId()))
                        .param("cityId", String.valueOf(delhi.getId()))
                        .param("name", "Akshardham Evening Boat Ride")
                        .param("type", "OUT_OF_CITY")
                        .param("recoveryLevel", "MODERATE")
                        .param("priceInr", "4900")
                        .param("active", "false")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/api/hospitals").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Akshardham Evening Boat Ride"))));

        mockMvc.perform(post("/admin/tours/" + savedTour.getId() + "/delete").with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/api/addons").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Akshardham Evening Boat Ride"))));

        assertThat(auditLogRepository.findTop200ByOrderByTimeDesc())
                .extracting(l -> l.getAction().name() + ":" + l.getEntityType())
                .contains("CREATE:CityTour", "UPDATE:CityTour", "DELETE:CityTour");
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void deleteCityWithHospitalsOrToursIsBlockedWithClearMessageAndRtlWorks() throws Exception {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();

        mockMvc.perform(post("/admin/cities/" + delhi.getId() + "/delete")
                        .param("returnTo", "/admin/cities/" + delhi.getId())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/cities/" + delhi.getId()))
                .andExpect(flash().attribute("cityError", containsString("hospitals and")))
                .andExpect(flash().attribute("cityError", containsString("tours. Remove or move them first")));

        assertThat(cityRepository.findById(delhi.getId())).isPresent();

        mockMvc.perform(get("/admin/tours").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("إدارة الجولات السياحية للمدن")));

        mockMvc.perform(get("/admin/cities/" + delhi.getId()).param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")));
    }
}
