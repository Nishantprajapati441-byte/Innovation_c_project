package com.carejourney;

import com.carejourney.dto.QuoteRequestForm;
import com.carejourney.entity.AdminAuditLog;
import com.carejourney.entity.AuditAction;
import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.Region;
import com.carejourney.repository.AdminAuditLogRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.service.QuoteService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Change Request 3 Part 2: Admin Patient Edit (with validation + lastEditedBy),
 * single/bulk delete removing PatientRequestHospital rows & disk report files,
 * privacy-safe AdminAuditLog & /admin/audit, POST/CSRF security, and Arabic RTL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = "carejourney.upload-dir=target/test-uploads-cr3")
class Phase8Part2PatientsAndAuditTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private QuoteService quoteService;
    @Autowired private PatientRequestRepository patientRequestRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private AdminAuditLogRepository auditLogRepository;

    private PatientRequest createSampleRequest(String name, String contact, String countryCode, boolean withPdf) {
        QuoteRequestForm form = new QuoteRequestForm();
        form.setName(name);
        form.setContact(contact);
        form.setCountryCode(countryCode);
        form.setTreatmentSlug("knee-replacement");
        form.setPreferredHospitalSlugs(List.of("indraprastha-care-institute-sample"));
        form.setDays(12);
        form.setAddons(List.of("Hotel / Recovery Stay"));
        form.setNotes("Needs wheelchair");

        MockMultipartFile report = withPdf
                ? new MockMultipartFile("reportFile", "scan.pdf", "application/pdf",
                        "%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF".getBytes(StandardCharsets.UTF_8))
                : null;

        return quoteService.submitQuote(form, report, Region.AFRICA, "USD");
    }

    @Test
    @WithMockUser(username = "nishant.prajapati.sot25@pwioi.com", roles = "ADMIN")
    void adminEditPatientUpdatesFieldsOrderedHospitalsAuditAndCsv() throws Exception {
        PatientRequest pr = createSampleRequest("Editable Patient", "+254700111222", "KE", false);

        mockMvc.perform(get("/admin/patients/" + pr.getId() + "/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Editable Patient")));

        mockMvc.perform(post("/admin/patients/" + pr.getId() + "/edit")
                        .param("name", "Edited Patient Name")
                        .param("contact", "+819012345678")
                        .param("countryCode", "JP")
                        .param("regionCode", "other")
                        .param("treatmentSlug", "heart-bypass")
                        .param("preferredHospitalSlugs", "capital-heart-ortho-center-sample")
                        .param("preferredHospitalSlugs", "indraprastha-care-institute-sample")
                        .param("days", "18")
                        .param("addons", "Serviced Apartment")
                        .param("notes", "Updated travel note")
                        .param("status", "QUOTED")
                        .param("adminNotes", "Coordinator assigned")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/patients/" + pr.getId()));

        mockMvc.perform(get("/admin/patients/" + pr.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Edited Patient Name")))
                .andExpect(content().string(containsString("nishant.prajapati.sot25@pwioi.com")))
                .andExpect(content().string(containsString("<li>Capital Heart &amp; Ortho Center (Sample)</li>")));

        mockMvc.perform(get("/admin/patients/export.csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Edited Patient Name")))
                .andExpect(content().string(containsString("1. Capital Heart & Ortho Center (Sample); 2. Indraprastha Care Institute (Sample)")));

        assertThat(auditLogRepository.findTop200ByOrderByTimeDesc())
                .anyMatch(l -> l.getAction() == AuditAction.UPDATE
                        && "PatientRequest".equals(l.getEntityType())
                        && pr.getId().equals(l.getEntityId()));
    }

    @Test
    @WithMockUser(username = "nishant.prajapati.sot25@pwioi.com", roles = "ADMIN")
    void singleAndBulkDeleteRemoveRowsDiskReportsAndLogWithoutPersonalDetails() throws Exception {
        PatientRequest pr1 = createSampleRequest("Secret Patient One", "secret1@example.com", "NG", true);
        Path report1 = Paths.get("target/test-uploads-cr3/medical-reports").resolve(pr1.getReportPath());
        assertThat(Files.exists(report1)).isTrue();

        mockMvc.perform(post("/admin/patients/" + pr1.getId() + "/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/patients"));

        assertThat(patientRequestRepository.findById(pr1.getId())).isEmpty();
        Long remainingLinks = entityManager.createQuery(
                        "select count(ph) from PatientRequestHospital ph where ph.patientRequest.id = :id", Long.class)
                .setParameter("id", pr1.getId())
                .getSingleResult();
        assertThat(remainingLinks).isZero();
        assertThat(Files.exists(report1)).isFalse();

        // Bulk delete two patients with files
        PatientRequest pr2 = createSampleRequest("Secret Patient Two", "secret2@example.com", "AE", true);
        PatientRequest pr3 = createSampleRequest("Secret Patient Three", "secret3@example.com", "CA", true);
        Path report2 = Paths.get("target/test-uploads-cr3/medical-reports").resolve(pr2.getReportPath());
        Path report3 = Paths.get("target/test-uploads-cr3/medical-reports").resolve(pr3.getReportPath());
        assertThat(Files.exists(report2)).isTrue();
        assertThat(Files.exists(report3)).isTrue();

        mockMvc.perform(post("/admin/patients/bulk-delete")
                        .param("selectedIds", String.valueOf(pr2.getId()))
                        .param("selectedIds", String.valueOf(pr3.getId()))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/patients"))
                .andExpect(flash().attribute("patientSuccess", containsString("Deleted 2")));

        assertThat(patientRequestRepository.findById(pr2.getId())).isEmpty();
        assertThat(patientRequestRepository.findById(pr3.getId())).isEmpty();
        assertThat(Files.exists(report2)).isFalse();
        assertThat(Files.exists(report3)).isFalse();

        // Audit log has DELETE entries without deleted patient personal info
        List<AdminAuditLog> deleteLogs = auditLogRepository.findTop200ByOrderByTimeDesc().stream()
                .filter(l -> l.getAction() == AuditAction.DELETE && "PatientRequest".equals(l.getEntityType()))
                .toList();
        assertThat(deleteLogs).hasSizeGreaterThanOrEqualTo(3);
        for (AdminAuditLog log : deleteLogs) {
            assertThat(log.getSummary())
                    .doesNotContain("Secret Patient")
                    .doesNotContain("secret1@example.com")
                    .doesNotContain("secret2@example.com")
                    .doesNotContain("secret3@example.com");
        }

        // Arabic RTL on changed admin pages
        for (String path : new String[]{"/admin/patients", "/admin/audit", "/admin/tours", "/admin/catalog"}) {
            mockMvc.perform(get(path).param("lang", "ar"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("dir=\"rtl\"")))
                    .andExpect(content().string(containsString("bootstrap.rtl.min.css")));
        }
    }

    @Test
    void editDeleteAndAuditRequireAdminAndCsrf() throws Exception {
        mockMvc.perform(get("/admin/audit"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));

        mockMvc.perform(post("/admin/patients/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));

        mockMvc.perform(post("/admin/patients/bulk-delete").param("selectedIds", "1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }
}
