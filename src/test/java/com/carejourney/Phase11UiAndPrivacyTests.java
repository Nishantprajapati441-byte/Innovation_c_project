package com.carejourney;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies UI/UX redesign elements, centralized CareJourney privacy messaging
 * across public templates, EN/FR/AR translation parity, RTL layout, and admin pagination.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase11UiAndPrivacyTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void privacyAndFaqReflectTrueCentralizedHandlingWithoutFalsePurgeClaim() throws Exception {
        mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Centralized CareJourney Intake")))
                .andExpect(content().string(containsString("Do not upload passport numbers.")))
                .andExpect(content().string(not(containsString("automatically purged or anonymized within 12 months"))));

        mockMvc.perform(get("/faq"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CareJourney India")))
                .andExpect(content().string(containsString("no personal data or report is ever auto-forwarded")));
    }

    @Test
    void homeAndQuoteAndDetailDisplayImprovedVisualsAndPrivacyExplanations() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/images/hero-carejourney.svg")))
                .andExpect(content().string(containsString("Your medical details stay inside CareJourney")))
                .andExpect(content().string(containsString("Indicative Pricing")));

        mockMvc.perform(get("/quote"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("q-stepper-wrap")))
                .andExpect(content().string(containsString("q-review-summary")))
                .andExpect(content().string(containsString("q-privacy-consent")))
                .andExpect(content().string(containsString("never forwarded automatically to hospitals")));

        mockMvc.perform(get("/hospitals/indraprastha-care-institute-sample"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Centralized CareJourney Enquiry")));
    }

    @Test
    void allMessageBundlesHaveFullKeyParityAndArabicRendersRtl() throws Exception {
        Properties base = loadProps("messages.properties");
        Properties fr = loadProps("messages_fr.properties");
        Properties ar = loadProps("messages_ar.properties");

        assertThat(fr.stringPropertyNames()).containsAll(base.stringPropertyNames());
        assertThat(ar.stringPropertyNames()).containsAll(base.stringPropertyNames());

        mockMvc.perform(get("/").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("خصوصية المريض أولاً")));

        mockMvc.perform(get("/quote").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Politique de confidentialité")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminListsSupportPaginationWithoutBreakingFilters() throws Exception {
        mockMvc.perform(get("/admin/hospitals").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hospitals Management")))
                .andExpect(content().string(containsString("Hospitals pagination")));

        mockMvc.perform(get("/admin/patients").param("page", "0").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Patient Requests")));

        mockMvc.perform(get("/admin/audit").param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Admin Audit Log")));
    }

    @Test
    void headerDisplaysTrustRibbonPreferencesDropdownsAndMultilingualLabels() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("cj-topbar")))
                .andExpect(content().string(containsString("header-region-btn")))
                .andExpect(content().string(containsString("header-currency-btn")))
                .andExpect(content().string(containsString("header-lang-btn")))
                .andExpect(content().string(containsString("navGuideDropdown")))
                .andExpect(content().string(containsString("Medical &amp; Recovery Travel")));

        mockMvc.perform(get("/").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Guide Patient")));

        mockMvc.perform(get("/").param("lang", "ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("دليل المريض")));
    }

    private static Properties loadProps(String resourceName) throws Exception {
        Properties props = new Properties();
        try (InputStreamReader reader = new InputStreamReader(
                new ClassPathResource(resourceName).getInputStream(), StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return props;
    }
}
