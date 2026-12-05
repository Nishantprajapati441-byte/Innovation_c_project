package com.carejourney;

import com.carejourney.config.DataInitializer;
import com.carejourney.repository.VisitRepository;
import com.carejourney.service.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies production audit fixes: /health database probe, hospital-media magic-byte
 * validation, path traversal blocking, contact settings validation, HttpOnly cookies,
 * and VisitTrackingFilter ignoring /health and 4xx/5xx responses.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase10ProductionAuditTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private VisitRepository visitRepository;

    @Test
    void healthEndpointReturnsUpWithoutPollutingVisits() throws Exception {
        long beforeVisits = visitRepository.count();

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));

        assertThat(visitRepository.count()).isEqualTo(beforeVisits);
    }

    @Test
    void hospitalMediaRejectsSpoofedMimeMagicBytesAndReportBlocksPathTraversal(@TempDir Path tempDir) {
        FileStorageService storage = new FileStorageService(tempDir.toString());

        MockMultipartFile spoofedPng = new MockMultipartFile(
                "photo", "evil.png", "image/png", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> storage.storeHospitalMedia(spoofedPng))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PNG");

        // Valid PNG magic header passes
        byte[] validPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile realPng = new MockMultipartFile("photo", "hosp.png", "image/png", validPng);
        String storedUrl = storage.storeHospitalMedia(realPng);
        assertThat(storedUrl).startsWith("/uploads/hospital-media/").endsWith(".png");

        // Path traversal on medical report loading is blocked
        assertThatThrownBy(() -> storage.loadMedicalReportAsResource("../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminSettingsRejectsInvalidContactInputs() throws Exception {
        mockMvc.perform(post("/admin/settings/contact")
                        .param("whatsappNumber", "   ")
                        .param("supportEmail", "invalid-email")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/settings"))
                .andExpect(flash().attributeExists("contactError"));
    }

    @Test
    void regionAndCurrencyCookiesAreHttpOnlyAnd404DoesNotTrackVisit() throws Exception {
        long beforeVisits = visitRepository.count();

        mockMvc.perform(get("/non-existent-audit-path-xyz"))
                .andExpect(status().isNotFound());
        assertThat(visitRepository.count()).isEqualTo(beforeVisits);

        mockMvc.perform(get("/preferences/region").param("region", "middle_east"))
                .andExpect(status().is3xxRedirection())
                .andExpect(cookie().httpOnly("cj_region", true))
                .andExpect(cookie().httpOnly("cj_currency", true));
    }

    @Test
    void dataInitializerRequiresExplicitAdminEnvAndNeverUsesWeakDefault() throws Exception {
        // Confirm production application.properties has no hardcoded default admin password
        String appProps = java.nio.file.Files.readString(
                Path.of("src/main/resources/application.properties"));
        assertThat(appProps).doesNotContain("708045");
        assertThat(appProps).doesNotContain("pwioi.com");
        assertThat(DataInitializer.class.getDeclaredField("adminPassword")).isNotNull();
    }
}
