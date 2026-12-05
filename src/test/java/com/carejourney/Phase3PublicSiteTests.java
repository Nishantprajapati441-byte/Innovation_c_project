package com.carejourney;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 3 public site routes, region/currency cookies,
 * city-first hospital finder REST API, cost comparison, tourism, and hospital detail pages.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase3PublicSiteTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void hospitalFinderShowsCityPromptInitiallyAndApiRequiresCity() throws Exception {
        mockMvc.perform(get("/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Select a city to see hospitals, prices and categories.")));

        mockMvc.perform(get("/api/hospitals"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hospitalFinderApiReturnsSortedHospitalsComparisonAndTourismForDelhi() throws Exception {
        mockMvc.perform(get("/api/hospitals")
                        .param("city", "delhi")
                        .param("treatment", "knee-replacement")
                        .param("currency", "AED")
                        .header("Accept-Language", "ar-AE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citySlug").value("delhi"))
                .andExpect(jsonPath("$.currency").value("AED"))
                .andExpect(jsonPath("$.hospitals", hasSize(2)))
                // Capital Heart & Ortho Center (295,000 INR) must sort before Indraprastha (440,000 INR)
                .andExpect(jsonPath("$.hospitals[0].slug").value("capital-heart-ortho-center-sample"))
                .andExpect(jsonPath("$.hospitals[1].slug").value("indraprastha-care-institute-sample"))
                .andExpect(jsonPath("$.comparison.savingsPercent", greaterThan(50)))
                .andExpect(jsonPath("$.tourism.inCityTours", hasSize(2)))
                .andExpect(jsonPath("$.tourism.outOfCityTours", hasSize(2)));
    }

    @Test
    void regionSwitchUpdatesCookiesAndRedirectsCleanly() throws Exception {
        mockMvc.perform(get("/preferences/region")
                        .param("region", "middle_east")
                        .param("redirect", "/hospitals"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/hospitals"))
                .andExpect(cookie().value("cj_region", "middle_east"))
                .andExpect(cookie().value("cj_currency", "AED"))
                .andExpect(cookie().value("cj_lang", "ar"));
    }

    @Test
    void hospitalDetailAndStaticPublicPagesRenderSuccessfully() throws Exception {
        mockMvc.perform(get("/hospitals/indraprastha-care-institute-sample"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Indraprastha Care Institute (Sample)")))
                .andExpect(content().string(containsString("Dr. Arvind Kulkarni (Sample)")));

        mockMvc.perform(get("/hospitals/non-existent-hospital"))
                .andExpect(status().isNotFound());

        for (String path : new String[]{"/treatments", "/cities", "/visa-guide", "/faq", "/contact", "/privacy", "/terms"}) {
            mockMvc.perform(get(path)).andExpect(status().isOk());
        }
    }

    @Test
    void groupedTreatmentsAndTransplantLegalNoticeWorkEndToEnd() throws Exception {
        mockMvc.perform(get("/hospitals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<optgroup")))
                .andExpect(content().string(containsString("Transplants")))
                .andExpect(content().string(containsString("Liver transplant")));

        mockMvc.perform(get("/treatments"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Transplants")))
                .andExpect(content().string(containsString("authorization committee")))
                .andExpect(content().string(containsString("Ayurveda Panchakarma")));

        mockMvc.perform(get("/api/hospitals")
                        .param("city", "delhi")
                        .param("treatment", "liver-transplant")
                        .param("currency", "USD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasTransplantSelected").value(true))
                .andExpect(jsonPath("$.transplantNotice", containsString("authorization committee")))
                .andExpect(jsonPath("$.hospitals[0].prices[?(@.treatmentSlug=='liver-transplant')].formattedConverted", hasItem("Price on request")))
                .andExpect(jsonPath("$.hospitals[0].prices[?(@.treatmentSlug=='bariatric-surgery')].formattedConverted", hasItem("from USD 3,451 to USD 4,284")))
                .andExpect(jsonPath("$.hospitals[0].prices[?(@.treatmentSlug=='bariatric-surgery')].stale", hasItem(true)))
                .andExpect(jsonPath("$.comparison").doesNotExist());
    }
}
