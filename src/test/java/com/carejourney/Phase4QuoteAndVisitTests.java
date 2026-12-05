package com.carejourney;

import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.Region;
import com.carejourney.filter.RateLimitFilter;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.VisitRepository;
import com.carejourney.service.AdminPatientService;
import com.carejourney.service.CountryRegionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 4 quote form submission, Bean Validation, private PDF upload,
 * honeypot anti-spam, IP rate limiting, and VisitTrackingFilter behavior.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "carejourney.upload-dir=target/test-uploads")
class Phase4QuoteAndVisitTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private VisitRepository visitRepository;
    @Autowired private RateLimitFilter rateLimitFilter;
    @Autowired private CountryRegionMapper countryRegionMapper;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private CityRepository cityRepository;
    @Autowired private AdminPatientService adminPatientService;

    @BeforeEach
    void resetState() {
        rateLimitFilter.clearAll();
    }

    @Test
    void quotePageRendersWithPassportWarningAndVisitIsTracked() throws Exception {
        long beforeVisits = visitRepository.count();

        mockMvc.perform(get("/quote"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Do not upload passport numbers.")));

        assertThat(visitRepository.count()).isEqualTo(beforeVisits + 1);
    }

    @Test
    void validQuoteWithPdfReportSavesRequestAndPrivateFile() throws Exception {
        long beforeCount = patientRequestRepository.count();
        byte[] pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile report = new MockMultipartFile(
                "reportFile", "lab-report.pdf", "application/pdf", pdfBytes);

        mockMvc.perform(multipart("/quote")
                        .file(report)
                        .param("name", "Amina Yusuf")
                        .param("contact", "+254712345678")
                        .param("countryCode", "KE")
                        .param("treatmentSlug", "knee-replacement")
                        .param("preferredHospitalSlugs", "indraprastha-care-institute-sample")
                        .param("preferredHospitalSlugs", "capital-heart-ortho-center-sample")
                        .param("days", "14")
                        .param("addons", "Wheelchair-Friendly Airport Transfer")
                        .param("notes", "Need Arabic/English interpreter")
                        .param("privacyConsent", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/quote"))
                .andExpect(flash().attribute("quoteSuccess", true));

        assertThat(patientRequestRepository.count()).isEqualTo(beforeCount + 1);
        var saved = adminPatientService.findById(
                patientRequestRepository.findAllByOrderByCreatedAtDesc().get(0).getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Amina Yusuf");
        assertThat(saved.getCountryCode()).isEqualTo("KE");
        assertThat(saved.getCountry()).isEqualTo("Kenya");
        assertThat(saved.getRegion()).isEqualTo(Region.AFRICA);
        assertThat(saved.getOrderedHospitalSummary())
                .contains("1. Indraprastha Care Institute (Sample)")
                .contains("2. Capital Heart & Ortho Center (Sample)");
        assertThat(saved.getReportPath()).endsWith(".pdf");
        assertThat(saved.getReportPath()).doesNotContain("lab-report");
    }

    @Test
    @Transactional
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void preferredHospitalsExcludesDraftEnforcesMaxThreeAndRejectsUnpublishedOnSubmit() throws Exception {
        var delhi = cityRepository.findBySlug("delhi").orElseThrow();
        Hospital draft = new Hospital();
        draft.setName("Secret Draft Hospital");
        draft.setSlug("secret-draft-hospital");
        draft.setCity(delhi);
        draft.setAddress("Draft Road");
        draft.setRating(new BigDecimal("4.5"));
        draft.setBeds(100);
        draft.setStatus(HospitalStatus.DRAFT);
        hospitalRepository.saveAndFlush(draft);

        // Options endpoint never returns DRAFT hospital
        mockMvc.perform(get("/api/hospitals/options").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Secret Draft Hospital"))));

        // Pre-selection from hospital detail link
        mockMvc.perform(get("/quote").param("hospital", "indraprastha-care-institute-sample"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-initial-selected=\"indraprastha-care-institute-sample\"")));

        // Choosing > 3 hospitals is rejected
        mockMvc.perform(multipart("/quote")
                        .param("name", "Four Picker")
                        .param("contact", "four@example.com")
                        .param("countryCode", "NG")
                        .param("days", "7")
                        .param("privacyConsent", "true")
                        .param("preferredHospitalSlugs", "indraprastha-care-institute-sample",
                                "capital-heart-ortho-center-sample",
                                "awadh-multispeciality-hospital-sample",
                                "coromandel-medcity-chennai-sample")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("at most 3")));

        // Submitting a DRAFT hospital is rejected cleanly
        mockMvc.perform(multipart("/quote")
                        .param("name", "Draft Picker")
                        .param("contact", "draft@example.com")
                        .param("countryCode", "NG")
                        .param("days", "7")
                        .param("privacyConsent", "true")
                        .param("preferredHospitalSlugs", "secret-draft-hospital")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("no longer available")));
    }

    @Test
    void countryListContainsAllIsoCountriesInEnFrArAndMapsRegionsCorrectly() throws Exception {
        assertThat(countryRegionMapper.getAllCountries(Locale.ENGLISH).size()).isGreaterThanOrEqualTo(240);
        assertThat(countryRegionMapper.getAllCountries(Locale.FRENCH))
                .anyMatch(c -> "JP".equals(c.code()) && c.name().toLowerCase(Locale.FRENCH).contains("japon"));
        assertThat(countryRegionMapper.getAllCountries(Locale.forLanguageTag("ar")))
                .anyMatch(c -> "AE".equals(c.code()) && c.name().contains("الإمارات"));

        assertThat(countryRegionMapper.suggestRegion("NG")).isEqualTo(Region.AFRICA);
        assertThat(countryRegionMapper.suggestRegion("AE")).isEqualTo(Region.MIDDLE_EAST);
        assertThat(countryRegionMapper.suggestRegion("EG")).isEqualTo(Region.MIDDLE_EAST);
        assertThat(countryRegionMapper.suggestRegion("CA")).isEqualTo(Region.WEST);
        assertThat(countryRegionMapper.suggestRegion("JP")).isEqualTo(Region.OTHER);

        mockMvc.perform(get("/quote?lang=fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Japon")));
    }

    @Test
    void invalidFileExtensionIsRejected() throws Exception {
        MockMultipartFile badFile = new MockMultipartFile(
                "reportFile", "malware.exe", "application/octet-stream", "MZ90".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/quote")
                        .file(badFile)
                        .param("name", "Test User")
                        .param("contact", "test@example.com")
                        .param("countryCode", "AE")
                        .param("days", "7")
                        .param("privacyConsent", "true")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Only PDF, JPG, and PNG files are allowed.")));
    }

    @Test
    void honeypotSubmissionIsNotSavedAndRateLimitBlocksSixthRequest() throws Exception {
        long beforeCount = patientRequestRepository.count();

        mockMvc.perform(multipart("/quote")
                        .param("name", "Spam Bot")
                        .param("contact", "bot@example.com")
                        .param("countryCode", "US")
                        .param("days", "5")
                        .param("website", "http://spam.example.com")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(patientRequestRepository.count()).isEqualTo(beforeCount);

        // Requests 2..5 succeed; 6th from same IP returns 429 Too Many Requests
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(multipart("/quote")
                            .param("name", "Valid " + i)
                            .param("contact", "user" + i + "@example.com")
                            .param("countryCode", "GB")
                            .param("days", "7")
                            .param("privacyConsent", "true")
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection());
        }

        mockMvc.perform(multipart("/quote")
                        .param("name", "Sixth Request")
                        .param("contact", "sixth@example.com")
                        .param("countryCode", "GB")
                        .param("days", "7")
                        .param("privacyConsent", "true")
                        .with(csrf()))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void quoteWithoutPrivacyConsentIsRejectedAndPreservesFormData() throws Exception {
        long beforeCount = patientRequestRepository.count();

        mockMvc.perform(multipart("/quote")
                        .param("name", "Consent Checker")
                        .param("contact", "+254700000111")
                        .param("countryCode", "KE")
                        .param("days", "10")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("privacy acknowledgement")))
                .andExpect(content().string(containsString("Consent Checker")))
                .andExpect(content().string(containsString("href=\"/privacy\"")));

        assertThat(patientRequestRepository.count()).isEqualTo(beforeCount);
    }
}
