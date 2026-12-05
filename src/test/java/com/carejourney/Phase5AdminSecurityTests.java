package com.carejourney;

import com.carejourney.filter.RateLimitFilter;
import com.carejourney.repository.AdminUserRepository;
import com.carejourney.repository.PatientRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 5 Spring Security protection, admin login, 5-attempt lockout,
 * dashboard, patient request workflow, private report download, CSV export, and visitors page.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "carejourney.upload-dir=target/test-uploads")
class Phase5AdminSecurityTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private RateLimitFilter rateLimitFilter;

    @BeforeEach
    void resetLockoutAndRateLimit() {
        rateLimitFilter.clearAll();
        adminUserRepository.findByEmailIgnoreCase("admin@carejourney.in").ifPresent(admin -> {
            admin.setFailedAttempts(0);
            admin.setLockedUntil(null);
            adminUserRepository.save(admin);
        });
    }

    @Test
    void unauthenticatedRequestsToAdminAreRedirectedAndPublicNavHasNoAdminLink() throws Exception {
        String homeHtml = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String navbarHtml = homeHtml.substring(homeHtml.indexOf("<header>"), homeHtml.indexOf("</header>"));
        org.assertj.core.api.Assertions.assertThat(navbarHtml).doesNotContain("/admin");
        org.assertj.core.api.Assertions.assertThat(homeHtml).contains("href=\"/admin/login\"");

        for (String path : new String[]{"/admin/dashboard", "/admin/patients", "/admin/visitors", "/admin/settings"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrlPattern("**/admin/login"));
        }
    }

    @Test
    void fiveFailedLoginsLockAccountForFifteenMinutes() throws Exception {
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/admin/login")
                            .param("email", "admin@carejourney.in")
                            .param("password", "WrongPassword!")
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/login?error=true"));
        }

        // 5th failure sets lockedUntil
        mockMvc.perform(post("/admin/login")
                        .param("email", "admin@carejourney.in")
                        .param("password", "WrongPassword!")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        var admin = adminUserRepository.findByEmailIgnoreCase("admin@carejourney.in").orElseThrow();
        assertThat(admin.getLockedUntil()).isNotNull();

        // Even with the right password, login is now blocked as locked
        mockMvc.perform(post("/admin/login")
                        .param("email", "admin@carejourney.in")
                        .param("password", "Care@Journey#2026")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login?locked=true"));
    }

    @Test
    void authenticatedAdminCanAccessDashboardManagePatientsDownloadReportAndExportCsv() throws Exception {
        // Submit a quote with a PDF report first
        byte[] pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile report = new MockMultipartFile("reportFile", "scan.pdf", "application/pdf", pdfBytes);
        mockMvc.perform(multipart("/quote")
                        .file(report)
                        .param("name", "Tariq Al-Mansoor")
                        .param("contact", "+971500000001")
                        .param("countryCode", "AE")
                        .param("days", "12")
                        .param("privacyConsent", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        var saved = patientRequestRepository.findAllByOrderByCreatedAtDesc().get(0);

        // Unauthenticated download of private report must be blocked
        mockMvc.perform(get("/admin/patients/" + saved.getId() + "/report"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));

        // Login as admin
        MvcResult loginResult = mockMvc.perform(post("/admin/login")
                        .param("email", "admin@carejourney.in")
                        .param("password", "Care@Journey#2026")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Admin Dashboard")));

        mockMvc.perform(get("/admin/patients").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tariq Al-Mansoor")));

        mockMvc.perform(get("/admin/patients/" + saved.getId() + "/report").session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".pdf")));

        mockMvc.perform(post("/admin/patients/" + saved.getId() + "/update")
                        .session(session)
                        .param("status", "QUOTED")
                        .param("adminNotes", "Sent package estimate")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/admin/patients/export.csv").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tariq Al-Mansoor")));

        mockMvc.perform(get("/admin/visitors").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Visitor Analytics")));

        mockMvc.perform(get("/admin/settings").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Change Admin Password")));
    }
}
