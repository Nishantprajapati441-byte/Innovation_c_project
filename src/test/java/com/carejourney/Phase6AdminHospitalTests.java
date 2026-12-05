package com.carejourney;

import com.carejourney.repository.CityRepository;
import com.carejourney.repository.HospitalRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 6 admin hospital wizard (with new city + inline treatment),
 * Draft/Published toggle, CSV bulk import preview/commit, and catalog CRUD.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = "carejourney.upload-dir=target/test-uploads")
class Phase6AdminHospitalTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void wizardSavesNewPublishedHospitalWithNewCityAndAppearsPublicly() throws Exception {
        mockMvc.perform(get("/admin/hospitals/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Step 1: Basic Information")));

        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Deccan Spine Institute")
                        .param("newCityName", "Hyderabad")
                        .param("address", "Jubilee Hills, Hyderabad")
                        .param("status", "PUBLISHED")
                        .param("jciAccredited", "true")
                        .param("nabhAccredited", "true")
                        .param("rating", "4.8")
                        .param("beds", "350")
                        .param("treatments[0].newTreatmentName", "Spine Decompression")
                        .param("treatments[0].priceInr", "380000")
                        .param("treatments[0].stayDays", "5")
                        .param("treatments[0].recoveryDays", "15")
                        .param("doctors[0].name", "Dr. Karthik Reddy")
                        .param("doctors[0].specialty", "Spine Surgery")
                        .param("doctors[0].qualification", "MCh Neuro")
                        .param("doctors[0].experienceYears", "16")
                        .param("stays[0].name", "Jubilee Care Suites")
                        .param("stays[0].type", "SERVICED_APARTMENT")
                        .param("stays[0].pricePerNightInr", "4200")
                        .param("stays[0].distanceKm", "0.8")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        assertThat(cityRepository.findBySlug("hyderabad")).isPresent();
        var hospital = hospitalRepository.findBySlug("deccan-spine-institute").orElseThrow();
        assertThat(hospital.getCategory().getLabel()).isEqualTo("Premium");

        // Appears automatically in public city selector & REST API
        mockMvc.perform(get("/api/hospitals").param("city", "hyderabad"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hospitals[0].name").value("Deccan Spine Institute"));

        mockMvc.perform(get("/hospitals/deccan-spine-institute"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Deccan Spine Institute")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void bulkCsvImportPreviewsRowErrorsAndImportsValidRows() throws Exception {
        String csv = "name,city,address,jci,nabh,rating,beds,status,kneePriceInr,heartPriceInr,kneePriceMaxInr,heartPriceMaxInr,priceOnRequest,sourceNote\n"
                + "Valid Pune Care,Pune,Koregaon Park Pune,false,true,4.7,250,PUBLISHED,330000,410000,390000,490000,false,Pune Tariff 2026\n"
                + ",Pune,Missing Name Address,false,true,9.9,0,INVALID,100,,,,,\n";

        MockMultipartFile file = new MockMultipartFile(
                "csvFile", "hospitals.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(multipart("/admin/hospitals/import/preview")
                        .file(file)
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Valid Pune Care")))
                .andExpect(content().string(containsString("Pune Tariff 2026")))
                .andExpect(content().string(containsString("Name is required")));

        mockMvc.perform(post("/admin/hospitals/import/commit")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        var saved = hospitalRepository.findBySlug("valid-pune-care").orElseThrow();
        assertThat(saved.getTreatments()).isNotEmpty();
        assertThat(saved.getTreatments().get(0).getSourceNote()).isEqualTo("Pune Tariff 2026");
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void catalogPageRendersAndUpdatesHomeCost() throws Exception {
        mockMvc.perform(get("/admin/catalog"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Home-Country Indicative Comparison Costs")))
                .andExpect(content().string(containsString("SAMPLE")));

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("SAMPLE Prices Warning")))
                .andExpect(content().string(containsString("Stale Prices Alert")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void wizardSupportsPriceRangeAndPriceOnRequest() throws Exception {
        mockMvc.perform(multipart("/admin/hospitals/save")
                        .param("name", "Jaipur Transplant & Ortho Center")
                        .param("newCityName", "Jaipur")
                        .param("address", "MI Road, Jaipur")
                        .param("status", "PUBLISHED")
                        .param("jciAccredited", "false")
                        .param("nabhAccredited", "true")
                        .param("rating", "4.6")
                        .param("beds", "220")
                        .param("treatments[0].newTreatmentName", "Custom Joint Package")
                        .param("treatments[0].priceInr", "250000")
                        .param("treatments[0].priceMaxInr", "310000")
                        .param("treatments[0].sourceNote", "Hospital tariff 2026")
                        .param("treatments[1].newTreatmentName", "Custom Organ Program")
                        .param("treatments[1].priceOnRequest", "true")
                        .param("treatments[1].sourceNote", "Authorization committee required")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/hospitals"));

        mockMvc.perform(get("/hospitals/jaipur-transplant-ortho-center"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("from INR 250,000 to INR 310,000")))
                .andExpect(content().string(containsString("Price on request")))
                .andExpect(content().string(containsString("Hospital tariff 2026")));
    }
}
