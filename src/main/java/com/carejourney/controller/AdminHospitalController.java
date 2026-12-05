package com.carejourney.controller;

import com.carejourney.dto.BulkHospitalPreviewRow;
import com.carejourney.dto.HospitalWizardForm;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.StayType;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.FacilityRepository;
import com.carejourney.repository.TreatmentRepository;
import com.carejourney.service.AdminHospitalService;
import com.carejourney.service.PaginationHelper;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Handles admin hospital listing, Draft/Published toggles, deletion,
 * the 9-step Add/Edit Hospital wizard, and CSV bulk import.
 */
@Controller
@RequestMapping("/admin/hospitals")
public class AdminHospitalController {

    private static final String IMPORT_PREVIEW_SESSION_KEY = "cj_bulk_hospital_preview";

    private final AdminHospitalService adminHospitalService;
    private final CityRepository cityRepository;
    private final TreatmentRepository treatmentRepository;
    private final FacilityRepository facilityRepository;

    public AdminHospitalController(
            AdminHospitalService adminHospitalService,
            CityRepository cityRepository,
            TreatmentRepository treatmentRepository,
            FacilityRepository facilityRepository) {
        this.adminHospitalService = adminHospitalService;
        this.cityRepository = cityRepository;
        this.treatmentRepository = treatmentRepository;
        this.facilityRepository = facilityRepository;
    }

    @GetMapping
    public String listHospitals(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        Page<Hospital> hospitalPage = PaginationHelper.toPage(
                adminHospitalService.searchHospitals(q), page, size);
        model.addAttribute("hospitals", hospitalPage.getContent());
        model.addAttribute("hospitalPage", hospitalPage);
        model.addAttribute("q", q != null ? q : "");
        return "admin/hospitals";
    }

    @PostMapping("/{id}/toggle-status")
    public String toggleStatus(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        adminHospitalService.toggleStatus(id);
        redirectAttributes.addFlashAttribute("hospitalMessage", "Hospital status updated.");
        return "redirect:/admin/hospitals";
    }

    @PostMapping("/{id}/delete")
    public String deleteHospital(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        adminHospitalService.deleteHospital(id);
        redirectAttributes.addFlashAttribute("hospitalMessage", "Hospital deleted.");
        return "redirect:/admin/hospitals";
    }

    @GetMapping("/new")
    public String newHospitalWizard(Model model) {
        HospitalWizardForm form = new HospitalWizardForm();
        form.getTreatments().add(new HospitalWizardForm.TreatmentRow());
        form.getDoctors().add(new HospitalWizardForm.DoctorRow());
        form.getStays().add(new HospitalWizardForm.StayRow());
        form.setLanguages(List.of("English"));
        model.addAttribute("wizardForm", form);
        populateWizardOptions(model);
        return "admin/hospital-wizard";
    }

    @GetMapping("/{id}/edit")
    public String editHospitalWizard(@PathVariable Long id, Model model) {
        HospitalWizardForm form = adminHospitalService.loadFormForEdit(id);
        if (form.getTreatments().isEmpty()) form.getTreatments().add(new HospitalWizardForm.TreatmentRow());
        if (form.getDoctors().isEmpty()) form.getDoctors().add(new HospitalWizardForm.DoctorRow());
        if (form.getStays().isEmpty()) form.getStays().add(new HospitalWizardForm.StayRow());
        model.addAttribute("wizardForm", form);
        populateWizardOptions(model);
        return "admin/hospital-wizard";
    }

    @PostMapping("/save")
    public String saveHospitalWizard(
            @Valid @ModelAttribute("wizardForm") HospitalWizardForm wizardForm,
            BindingResult bindingResult,
            @RequestParam(value = "doctorPhotoFiles", required = false) List<MultipartFile> doctorPhotoFiles,
            @RequestParam(value = "hospitalPhotoFiles", required = false) List<MultipartFile> hospitalPhotoFiles,
            Model model,
            RedirectAttributes redirectAttributes) {

        if (bindingResult.hasErrors()) {
            populateWizardOptions(model);
            return "admin/hospital-wizard";
        }

        try {
            adminHospitalService.saveHospitalWizard(wizardForm, doctorPhotoFiles, hospitalPhotoFiles);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("wizardError", ex.getMessage());
            populateWizardOptions(model);
            return "admin/hospital-wizard";
        }

        redirectAttributes.addFlashAttribute("hospitalMessage", "Hospital saved successfully.");
        return "redirect:/admin/hospitals";
    }

    @GetMapping("/import")
    public String importPage() {
        return "admin/hospital-import";
    }

    @GetMapping("/import/template.csv")
    public ResponseEntity<byte[]> downloadCsvTemplate() {
        String template = "name,city,address,jci,nabh,rating,beds,status,kneePriceInr,heartPriceInr,kneePriceMaxInr,heartPriceMaxInr,priceOnRequest,sourceNote\n"
                + "Sample Metro Hospital,Delhi,Saket District Centre New Delhi,true,true,4.8,450,PUBLISHED,420000,510000,480000,590000,false,Hospital tariff 2026\n"
                + "Sample Heritage Care,Jaipur,Tonk Road Jaipur,false,true,4.6,220,DRAFT,,, , ,true,Custom quote on medical review\n";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"carejourney-hospitals-template.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(template.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/import/preview")
    public String previewCsvImport(
            @RequestParam("csvFile") MultipartFile csvFile,
            HttpSession session,
            Model model) {
        if (csvFile == null || csvFile.isEmpty()) {
            model.addAttribute("importError", "Please select a CSV file to upload.");
            return "admin/hospital-import";
        }
        List<BulkHospitalPreviewRow> previewRows = adminHospitalService.parseCsvPreview(csvFile);
        session.setAttribute(IMPORT_PREVIEW_SESSION_KEY, previewRows);
        model.addAttribute("previewRows", previewRows);
        model.addAttribute("validCount", previewRows.stream().filter(BulkHospitalPreviewRow::isValid).count());
        return "admin/hospital-import";
    }

    @PostMapping("/import/commit")
    @SuppressWarnings("unchecked")
    public String commitCsvImport(HttpSession session, RedirectAttributes redirectAttributes) {
        List<BulkHospitalPreviewRow> rows =
                (List<BulkHospitalPreviewRow>) session.getAttribute(IMPORT_PREVIEW_SESSION_KEY);
        if (rows == null || rows.isEmpty()) {
            redirectAttributes.addFlashAttribute("hospitalMessage", "No CSV preview rows found to import.");
            return "redirect:/admin/hospitals/import";
        }
        int imported = adminHospitalService.importValidPreviewRows(rows);
        session.removeAttribute(IMPORT_PREVIEW_SESSION_KEY);
        redirectAttributes.addFlashAttribute("hospitalMessage", "Imported " + imported + " hospital(s) successfully.");
        return "redirect:/admin/hospitals";
    }

    private void populateWizardOptions(Model model) {
        model.addAttribute("cities", cityRepository.findAll());
        model.addAttribute("treatments", treatmentRepository.findAllByOrderByCategoryAscNameAsc());
        java.util.Map<com.carejourney.entity.TreatmentCategory, List<com.carejourney.entity.Treatment>> grouped =
                new java.util.LinkedHashMap<>();
        for (com.carejourney.entity.Treatment t : treatmentRepository.findAllByOrderByCategoryAscNameAsc()) {
            grouped.computeIfAbsent(t.getCategory(), k -> new java.util.ArrayList<>()).add(t);
        }
        model.addAttribute("groupedTreatments", grouped);
        model.addAttribute("facilities", facilityRepository.findAllByOrderByLabelEnAsc());
        model.addAttribute("statuses", HospitalStatus.values());
        model.addAttribute("stayTypes", StayType.values());
        model.addAttribute("languageOptions", List.of("English", "Arabic", "French", "Hindi", "Swahili", "Russian"));
    }
}
