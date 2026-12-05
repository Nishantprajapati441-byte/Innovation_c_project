package com.carejourney.service;

import com.carejourney.dto.PatientEditForm;
import com.carejourney.entity.*;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.TreatmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Handles searching, filtering, editing, deleting (including bulk delete, PatientRequestHospital
 * cleanup, and disk report removal), audit logging, and CSV exporting for patient requests.
 */
@Service
public class AdminPatientService {

    private static final Logger log = LoggerFactory.getLogger(AdminPatientService.class);

    public record DeleteOutcome(int deletedCount, List<String> fileWarnings) {}

    private final PatientRequestRepository patientRequestRepository;
    private final TreatmentRepository treatmentRepository;
    private final HospitalRepository hospitalRepository;
    private final CountryRegionMapper countryRegionMapper;
    private final FileStorageService fileStorageService;
    private final AdminAuditService auditService;

    public AdminPatientService(
            PatientRequestRepository patientRequestRepository,
            TreatmentRepository treatmentRepository,
            HospitalRepository hospitalRepository,
            CountryRegionMapper countryRegionMapper,
            FileStorageService fileStorageService,
            AdminAuditService auditService) {
        this.patientRequestRepository = patientRequestRepository;
        this.treatmentRepository = treatmentRepository;
        this.hospitalRepository = hospitalRepository;
        this.countryRegionMapper = countryRegionMapper;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<PatientRequest> findFiltered(
            String query,
            String statusFilter,
            String regionFilter,
            String countryFilter,
            Long treatmentId) {

        List<PatientRequest> all = patientRequestRepository.findAllByOrderByCreatedAtDesc();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);

        return all.stream()
                .filter(p -> {
                    initializeRelations(p);
                    if (!q.isEmpty()) {
                        boolean matchesText = (p.getName() != null && p.getName().toLowerCase(Locale.ROOT).contains(q))
                                || (p.getContact() != null && p.getContact().toLowerCase(Locale.ROOT).contains(q))
                                || (p.getCountry() != null && p.getCountry().toLowerCase(Locale.ROOT).contains(q))
                                || (p.getCountryCode() != null && p.getCountryCode().toLowerCase(Locale.ROOT).contains(q));
                        if (!matchesText) return false;
                    }
                    if (statusFilter != null && !statusFilter.isBlank()) {
                        if (!p.getStatus().name().equalsIgnoreCase(statusFilter.trim())) return false;
                    }
                    if (regionFilter != null && !regionFilter.isBlank()) {
                        if (p.getRegion() != null && p.getRegion() != Region.fromCode(regionFilter.trim())) return false;
                    }
                    if (countryFilter != null && !countryFilter.isBlank()) {
                        String cf = countryFilter.trim().toLowerCase(Locale.ROOT);
                        boolean matchCode = p.getCountryCode() != null && p.getCountryCode().equalsIgnoreCase(cf);
                        boolean matchName = p.getCountry() != null && p.getCountry().toLowerCase(Locale.ROOT).contains(cf);
                        if (!matchCode && !matchName) return false;
                    }
                    if (treatmentId != null) {
                        if (p.getTreatment() == null || !treatmentId.equals(p.getTreatment().getId())) return false;
                    }
                    return true;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PatientRequest> findLatestTen() {
        List<PatientRequest> list = patientRequestRepository.findTop10ByOrderByCreatedAtDesc();
        list.forEach(this::initializeRelations);
        return list;
    }

    @Transactional(readOnly = true)
    public Optional<PatientRequest> findById(Long id) {
        Optional<PatientRequest> opt = patientRequestRepository.findById(id);
        opt.ifPresent(this::initializeRelations);
        return opt;
    }

    @Transactional(readOnly = true)
    public PatientEditForm loadEditForm(Long id) {
        PatientRequest pr = patientRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Patient request not found."));
        initializeRelations(pr);

        PatientEditForm form = new PatientEditForm();
        form.setName(pr.getName());
        form.setContact(pr.getContact());
        form.setCountryCode(pr.getCountryCode());
        form.setRegionCode(pr.getRegion() != null ? pr.getRegion().getCode() : "other");
        form.setTreatmentSlug(pr.getTreatment() != null ? pr.getTreatment().getSlug() : "");
        form.setDays(pr.getDays());
        form.setNotes(pr.getNotes());
        form.setStatus(pr.getStatus());
        form.setAdminNotes(pr.getAdminNotes());

        List<String> hospitalSlugs = new ArrayList<>();
        if (pr.getPreferredHospitals() != null && !pr.getPreferredHospitals().isEmpty()) {
            pr.getPreferredHospitals().forEach(ph -> hospitalSlugs.add(ph.getHospital().getSlug()));
        } else if (pr.getHospital() != null) {
            hospitalSlugs.add(pr.getHospital().getSlug());
        }
        form.setPreferredHospitalSlugs(hospitalSlugs);

        List<String> addonList = new ArrayList<>();
        if (pr.getAddons() != null && !pr.getAddons().isBlank()) {
            for (String token : pr.getAddons().split("\\s*,\\s*")) {
                if (!token.isBlank()) {
                    addonList.add(token.trim());
                }
            }
        }
        form.setAddons(addonList);
        return form;
    }

    @Transactional
    public PatientRequest updateStatusAndNotes(Long id, RequestStatus status, String adminNotes) {
        PatientRequest pr = patientRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Patient request not found"));
        String editor = AdminAuditService.currentAdminEmail();
        pr.setStatus(status);
        pr.setAdminNotes(adminNotes != null ? adminNotes.trim() : null);
        pr.setLastEditedAt(LocalDateTime.now());
        pr.setLastEditedBy(editor);
        PatientRequest saved = patientRequestRepository.save(pr);
        auditService.record(editor, AuditAction.UPDATE, "PatientRequest", saved.getId(),
                "Updated status=" + saved.getStatus().name() + " for patient request #" + saved.getId());
        return saved;
    }

    @Transactional
    public PatientRequest editPatient(Long id, PatientEditForm form) {
        PatientRequest pr = patientRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Patient request not found"));

        List<String> distinctSlugs = new ArrayList<>(new LinkedHashSet<>(
                form.getPreferredHospitalSlugs() != null ? form.getPreferredHospitalSlugs() : List.of()));
        distinctSlugs.removeIf(s -> s == null || s.isBlank());
        if (distinctSlugs.size() > 3) {
            throw new IllegalArgumentException("You can choose at most 3 preferred hospitals.");
        }

        List<Hospital> selectedHospitals = new ArrayList<>();
        for (String slug : distinctSlugs) {
            Hospital h = hospitalRepository.findBySlug(slug.trim())
                    .orElseThrow(() -> new IllegalArgumentException("Selected hospital not found: " + slug));
            selectedHospitals.add(h);
        }

        String isoCode = form.getCountryCode().trim().toUpperCase(Locale.ROOT);
        String readableCountry = countryRegionMapper.getDisplayCountry(isoCode, Locale.ENGLISH);
        if (readableCountry.isBlank()) {
            readableCountry = isoCode;
        }
        Region effectiveRegion = (form.getRegionCode() != null && !form.getRegionCode().isBlank())
                ? Region.fromCode(form.getRegionCode())
                : countryRegionMapper.suggestRegion(isoCode);

        pr.setName(form.getName().trim());
        pr.setContact(form.getContact().trim());
        pr.setCountryCode(isoCode);
        pr.setCountry(readableCountry);
        pr.setRegion(effectiveRegion);
        pr.setDays(form.getDays());
        pr.setNotes(form.getNotes() != null && !form.getNotes().isBlank() ? form.getNotes().trim() : null);
        pr.setStatus(form.getStatus() != null ? form.getStatus() : RequestStatus.NEW);
        pr.setAdminNotes(form.getAdminNotes() != null && !form.getAdminNotes().isBlank() ? form.getAdminNotes().trim() : null);

        if (form.getTreatmentSlug() != null && !form.getTreatmentSlug().isBlank()) {
            Treatment t = treatmentRepository.findBySlug(form.getTreatmentSlug().trim()).orElse(null);
            pr.setTreatment(t);
        } else {
            pr.setTreatment(null);
        }

        if (form.getAddons() != null && !form.getAddons().isEmpty()) {
            List<String> cleaned = form.getAddons().stream().filter(a -> a != null && !a.isBlank()).map(String::trim).toList();
            pr.setAddons(cleaned.isEmpty() ? null : String.join(", ", cleaned));
        } else {
            pr.setAddons(null);
        }

        // Flush cleared join rows before inserting updated ordered rows
        pr.getPreferredHospitals().clear();
        patientRequestRepository.saveAndFlush(pr);

        for (int i = 0; i < selectedHospitals.size(); i++) {
            PatientRequestHospital link = new PatientRequestHospital();
            link.setPatientRequest(pr);
            link.setHospital(selectedHospitals.get(i));
            link.setPreferenceOrder(i + 1);
            pr.getPreferredHospitals().add(link);
        }
        pr.setHospital(selectedHospitals.isEmpty() ? null : selectedHospitals.get(0));

        String editor = AdminAuditService.currentAdminEmail();
        pr.setLastEditedAt(LocalDateTime.now());
        pr.setLastEditedBy(editor);

        PatientRequest saved = patientRequestRepository.saveAndFlush(pr);
        auditService.record(editor, AuditAction.UPDATE, "PatientRequest", saved.getId(),
                "Edited patient request #" + saved.getId() + " (status=" + saved.getStatus().name()
                        + ", hospitals=" + selectedHospitals.size() + ")");
        return saved;
    }

    /**
     * Deletes one or more patient requests along with their PatientRequestHospital rows,
     * records an anonymous audit log entry (id + action only), and removes attached report files.
     */
    @Transactional
    public DeleteOutcome deletePatients(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new DeleteOutcome(0, List.of());
        }
        List<Long> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        int deletedCount = 0;
        List<String> warnings = new ArrayList<>();
        String editor = AdminAuditService.currentAdminEmail();

        for (Long id : distinctIds) {
            Optional<PatientRequest> opt = patientRequestRepository.findById(id);
            if (opt.isEmpty()) {
                continue;
            }
            PatientRequest pr = opt.get();
            String reportPath = pr.getReportPath();

            patientRequestRepository.delete(pr);
            patientRequestRepository.flush();
            deletedCount++;

            // Audit log stores ONLY id and action — never personal patient details
            auditService.record(editor, AuditAction.DELETE, "PatientRequest", id,
                    "Deleted patient request #" + id);

            if (reportPath != null && !reportPath.isBlank()) {
                boolean fileDeleted = fileStorageService.deleteMedicalReport(reportPath);
                if (!fileDeleted) {
                    String warn = "Request #" + id + " deleted, but report file '" + reportPath + "' could not be removed from disk.";
                    log.warn(warn);
                    warnings.add(warn);
                }
            }
        }
        return new DeleteOutcome(deletedCount, warnings);
    }

    public String buildCsv(List<PatientRequest> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("ID,CreatedAt,Name,Contact,CountryCode,Country,Region,Treatment,PreferredHospitals,Days,Currency,Addons,Status,AdminNotes\n");
        for (PatientRequest p : rows) {
            sb.append(p.getId()).append(',')
              .append(csvCell(p.getCreatedAt() != null ? p.getCreatedAt().toString() : "")).append(',')
              .append(csvCell(p.getName())).append(',')
              .append(csvCell(p.getContact())).append(',')
              .append(csvCell(p.getCountryCode())).append(',')
              .append(csvCell(p.getCountry())).append(',')
              .append(csvCell(p.getRegion() != null ? p.getRegion().getCode() : "")).append(',')
              .append(csvCell(p.getTreatment() != null ? p.getTreatment().getName() : "")).append(',')
              .append(csvCell(p.getOrderedHospitalSummary())).append(',')
              .append(p.getDays()).append(',')
              .append(csvCell(p.getCurrency())).append(',')
              .append(csvCell(p.getAddons())).append(',')
              .append(csvCell(p.getStatus().name())).append(',')
              .append(csvCell(p.getAdminNotes()))
              .append('\n');
        }
        return sb.toString();
    }

    private void initializeRelations(PatientRequest p) {
        if (p.getTreatment() != null) {
            p.getTreatment().getName();
        }
        if (p.getHospital() != null) {
            p.getHospital().getName();
        }
        if (p.getPreferredHospitals() != null) {
            p.getPreferredHospitals().forEach(ph -> ph.getHospital().getName());
        }
        if (p.getTravelPlan() != null) {
            p.getTravelPlan().isExploreEnabled();
        }
    }

    private String csvCell(String raw) {
        if (raw == null) {
            return "\"\"";
        }
        String value = raw.replace("\r", " ").replace("\n", " ");
        if (!value.isEmpty() && ("=+-@".indexOf(value.charAt(0)) >= 0)) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
