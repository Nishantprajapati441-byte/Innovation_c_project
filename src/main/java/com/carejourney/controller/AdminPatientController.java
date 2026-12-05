package com.carejourney.controller;

import com.carejourney.dto.PatientEditForm;
import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.Region;
import com.carejourney.entity.RequestStatus;
import com.carejourney.repository.TreatmentRepository;
import com.carejourney.service.AdminPatientService;
import com.carejourney.service.CountryRegionMapper;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.ExploreIndiaService;
import com.carejourney.service.FileStorageService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.PaginationHelper;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Handles admin viewing, filtering, full editing, single/bulk deletion,
 * private medical report downloads, and CSV export of patient quote requests.
 */
@Controller
@RequestMapping("/admin/patients")
public class AdminPatientController {

    private final AdminPatientService patientService;
    private final TreatmentRepository treatmentRepository;
    private final HospitalService hospitalService;
    private final CountryRegionMapper countryRegionMapper;
    private final FileStorageService fileStorageService;
    private final ExploreIndiaService exploreIndiaService;
    private final CurrencyService currencyService;

    public AdminPatientController(
            AdminPatientService patientService,
            TreatmentRepository treatmentRepository,
            HospitalService hospitalService,
            CountryRegionMapper countryRegionMapper,
            FileStorageService fileStorageService,
            ExploreIndiaService exploreIndiaService,
            CurrencyService currencyService) {
        this.patientService = patientService;
        this.treatmentRepository = treatmentRepository;
        this.hospitalService = hospitalService;
        this.countryRegionMapper = countryRegionMapper;
        this.fileStorageService = fileStorageService;
        this.exploreIndiaService = exploreIndiaService;
        this.currencyService = currencyService;
    }

    @GetMapping
    public String listPatients(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) Long treatmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {

        Page<PatientRequest> patientPage = PaginationHelper.toPage(
                patientService.findFiltered(q, status, region, country, treatmentId), page, size);
        model.addAttribute("requests", patientPage.getContent());
        model.addAttribute("patientPage", patientPage);
        model.addAttribute("treatments", treatmentRepository.findAllByOrderByCategoryAscNameAsc());
        model.addAttribute("statuses", RequestStatus.values());
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("status", status != null ? status : "");
        model.addAttribute("region", region != null ? region : "");
        model.addAttribute("country", country != null ? country : "");
        model.addAttribute("treatmentId", treatmentId);
        return "admin/patients";
    }

    @GetMapping("/{id}")
    public String patientDetail(@PathVariable Long id, Model model) {
        PatientRequest pr = patientService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        model.addAttribute("req", pr);
        model.addAttribute("statuses", RequestStatus.values());

        if (pr.getTravelPlan() != null && pr.getTravelPlan().isExploreEnabled()) {
            var plan = pr.getTravelPlan();
            model.addAttribute("travelPlan", plan);
            model.addAttribute("travelDestinations", exploreIndiaService.parseStringListJson(plan.getSelectedDestinationsJson()));
            model.addAttribute("travelBreakdown", exploreIndiaService.parseBreakdownJson(plan.getBudgetBreakdownJson()));
            model.addAttribute("travelItinerary", exploreIndiaService.parseItineraryJson(plan.getItineraryJson()));
            if (plan.getEstimatedMinInr() != null && plan.getEstimatedMaxInr() != null) {
                String curr = CurrencyService.normalizeCurrency(plan.getSelectedCurrency());
                long cMin = currencyService.convertInr(plan.getEstimatedMinInr().intValue(), curr);
                long cMax = currencyService.convertInr(plan.getEstimatedMaxInr().intValue(), curr);
                model.addAttribute("travelBudgetConverted",
                        currencyService.formatAmount(cMin, curr) + " – " + currencyService.formatAmount(cMax, curr));
                model.addAttribute("travelBudgetInr",
                        currencyService.formatInr(plan.getEstimatedMinInr()) + " – " + currencyService.formatInr(plan.getEstimatedMaxInr()));
            }
        }
        return "admin/patient-detail";
    }

    @GetMapping("/{id}/edit")
    public String editPatientPage(@PathVariable Long id, Model model) {
        PatientRequest pr = patientService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        if (!model.containsAttribute("editForm")) {
            model.addAttribute("editForm", patientService.loadEditForm(id));
        }
        populateEditOptions(model, pr);
        return "admin/patient-edit";
    }

    @PostMapping("/{id}/edit")
    public String savePatientEdit(
            @PathVariable Long id,
            @Valid @ModelAttribute("editForm") PatientEditForm editForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        PatientRequest existing = patientService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

        if (bindingResult.hasErrors()) {
            populateEditOptions(model, existing);
            return "admin/patient-edit";
        }

        try {
            patientService.editPatient(id, editForm);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("editError", ex.getMessage());
            populateEditOptions(model, existing);
            return "admin/patient-edit";
        }

        redirectAttributes.addFlashAttribute("savedSuccess", true);
        return "redirect:/admin/patients/" + id;
    }

    @PostMapping("/{id}/update")
    public String updatePatient(
            @PathVariable Long id,
            @RequestParam RequestStatus status,
            @RequestParam(required = false) String adminNotes,
            RedirectAttributes redirectAttributes) {
        patientService.updateStatusAndNotes(id, status, adminNotes);
        redirectAttributes.addFlashAttribute("savedSuccess", true);
        return "redirect:/admin/patients/" + id;
    }

    @PostMapping("/{id}/delete")
    public String deletePatient(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        AdminPatientService.DeleteOutcome outcome = patientService.deletePatients(List.of(id));
        if (outcome.deletedCount() > 0) {
            redirectAttributes.addFlashAttribute("patientSuccess",
                    "Patient request #" + id + " and its associated data were deleted.");
        } else {
            redirectAttributes.addFlashAttribute("patientError", "Patient request not found.");
        }
        if (!outcome.fileWarnings().isEmpty()) {
            redirectAttributes.addFlashAttribute("patientWarning", String.join(" ", outcome.fileWarnings()));
        }
        return "redirect:/admin/patients";
    }

    @PostMapping("/bulk-delete")
    public String bulkDeletePatients(
            @RequestParam(value = "selectedIds", required = false) List<Long> selectedIds,
            RedirectAttributes redirectAttributes) {
        if (selectedIds == null || selectedIds.isEmpty()) {
            redirectAttributes.addFlashAttribute("patientError", "Please select at least one patient request to delete.");
            return "redirect:/admin/patients";
        }
        AdminPatientService.DeleteOutcome outcome = patientService.deletePatients(selectedIds);
        redirectAttributes.addFlashAttribute("patientSuccess",
                "Deleted " + outcome.deletedCount() + " patient request(s) permanently.");
        if (!outcome.fileWarnings().isEmpty()) {
            redirectAttributes.addFlashAttribute("patientWarning", String.join(" ", outcome.fileWarnings()));
        }
        return "redirect:/admin/patients";
    }

    @GetMapping("/{id}/report")
    public ResponseEntity<Resource> downloadMedicalReport(@PathVariable Long id) {
        PatientRequest pr = patientService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        if (pr.getReportPath() == null || pr.getReportPath().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No report attached");
        }
        Resource resource = fileStorageService.loadMedicalReportAsResource(pr.getReportPath());
        String safeFilename = java.nio.file.Paths.get(pr.getReportPath()).getFileName().toString()
                .replaceAll("[^A-Za-z0-9._-]", "_");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeFilename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) Long treatmentId) {

        List<PatientRequest> rows = patientService.findFiltered(q, status, region, country, treatmentId);
        String csv = patientService.buildCsv(rows);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"carejourney-patient-requests.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    private void populateEditOptions(Model model, PatientRequest pr) {
        model.addAttribute("req", pr);
        model.addAttribute("countries", countryRegionMapper.getAllCountries(LocaleContextHolder.getLocale()));
        model.addAttribute("regions", Region.values());
        model.addAttribute("groupedTreatments", hospitalService.getGroupedTreatments());
        model.addAttribute("hospitalOptions", hospitalService.getHospitalOptions(null, null, pr.getCurrency()));
        model.addAttribute("statuses", RequestStatus.values());

        Set<String> mergedAddons = new LinkedHashSet<>(hospitalService.getQuoteAddonOptions(null, pr.getCurrency()));
        PatientEditForm form = (PatientEditForm) model.getAttribute("editForm");
        if (form != null && form.getAddons() != null) {
            form.getAddons().stream().filter(a -> a != null && !a.isBlank()).forEach(mergedAddons::add);
        }
        model.addAttribute("addonOptions", new ArrayList<>(mergedAddons));
    }
}
