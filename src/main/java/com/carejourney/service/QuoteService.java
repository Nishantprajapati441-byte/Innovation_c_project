package com.carejourney.service;

import com.carejourney.dto.ItineraryDayDto;
import com.carejourney.dto.PatientRequestCreatedEvent;
import com.carejourney.dto.QuoteRequestForm;
import com.carejourney.dto.ScheduleValidationResult;
import com.carejourney.dto.TravelBudgetRequest;
import com.carejourney.dto.TravelBudgetResponse;
import com.carejourney.entity.*;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.TreatmentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Handles validation, private report storage, up to 3 ordered preferred hospitals,
 * and database persistence for incoming patient quote requests.
 */
@Service
public class QuoteService {

    private final PatientRequestRepository patientRequestRepository;
    private final TreatmentRepository treatmentRepository;
    private final HospitalRepository hospitalRepository;
    private final FileStorageService fileStorageService;
    private final CountryRegionMapper countryRegionMapper;
    private final ExploreIndiaService exploreIndiaService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public QuoteService(
            PatientRequestRepository patientRequestRepository,
            TreatmentRepository treatmentRepository,
            HospitalRepository hospitalRepository,
            FileStorageService fileStorageService,
            CountryRegionMapper countryRegionMapper,
            ExploreIndiaService exploreIndiaService,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.patientRequestRepository = patientRequestRepository;
        this.treatmentRepository = treatmentRepository;
        this.hospitalRepository = hospitalRepository;
        this.fileStorageService = fileStorageService;
        this.countryRegionMapper = countryRegionMapper;
        this.exploreIndiaService = exploreIndiaService;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public PatientRequest submitQuote(
            QuoteRequestForm form,
            MultipartFile reportFile,
            Region fallbackRegion,
            String currency) {

        List<String> distinctSlugs = new ArrayList<>(new LinkedHashSet<>(
                form.getPreferredHospitalSlugs() != null ? form.getPreferredHospitalSlugs() : List.of()));
        distinctSlugs.removeIf(s -> s == null || s.isBlank());
        if (distinctSlugs.size() > 3) {
            throw new IllegalArgumentException("You can choose at most 3 preferred hospitals.");
        }

        List<Hospital> selectedHospitals = new ArrayList<>();
        for (String slug : distinctSlugs) {
            Hospital h = hospitalRepository.findBySlugAndStatus(slug.trim(), HospitalStatus.PUBLISHED)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "One or more selected hospitals are no longer available. Please choose again from the updated list."));
            selectedHospitals.add(h);
        }

        String storedReportPath = fileStorageService.storeMedicalReport(reportFile);

        String isoCode = form.getCountryCode().trim().toUpperCase(Locale.ROOT);
        String readableCountry = countryRegionMapper.getDisplayCountry(isoCode, Locale.ENGLISH);
        if (readableCountry.isBlank()) {
            readableCountry = isoCode;
        }

        Region effectiveRegion = (form.getRegionCode() != null && !form.getRegionCode().isBlank())
                ? Region.fromCode(form.getRegionCode())
                : countryRegionMapper.suggestRegion(isoCode);
        if (effectiveRegion == null) {
            effectiveRegion = fallbackRegion;
        }

        String effectiveCurrency = (form.getPreferredCurrency() != null && !form.getPreferredCurrency().isBlank())
                ? form.getPreferredCurrency()
                : currency;

        PatientRequest req = new PatientRequest();
        req.setName(form.getName().trim());
        req.setContact(form.getContact().trim());
        req.setCountryCode(isoCode);
        req.setCountry(readableCountry);
        req.setRegion(effectiveRegion);
        req.setDays(form.getDays());
        req.setCurrency(CurrencyService.normalizeCurrency(effectiveCurrency));
        req.setStatus(RequestStatus.NEW);
        req.setReportPath(storedReportPath);
        req.setNotes(form.getNotes() != null ? form.getNotes().trim() : null);
        if (form.getExternalHospitalPreference() != null && !form.getExternalHospitalPreference().isBlank()) {
            String extPref = form.getExternalHospitalPreference().trim();
            req.setExternalHospitalPreference(extPref.length() > 400 ? extPref.substring(0, 400) : extPref);
        }

        if (form.getAddons() != null && !form.getAddons().isEmpty()) {
            req.setAddons(String.join(", ", form.getAddons()));
        }

        if (form.getTreatmentSlug() != null && !form.getTreatmentSlug().isBlank()) {
            treatmentRepository.findBySlug(form.getTreatmentSlug().trim())
                    .ifPresent(req::setTreatment);
        }

        if (!selectedHospitals.isEmpty()) {
            req.setHospital(selectedHospitals.get(0));
            for (int i = 0; i < selectedHospitals.size(); i++) {
                PatientRequestHospital prh = new PatientRequestHospital();
                prh.setPatientRequest(req);
                prh.setHospital(selectedHospitals.get(i));
                prh.setPreferenceOrder(i + 1);
                req.getPreferredHospitals().add(prh);
            }
        }

        List<String> cleanDestSlugs = form.getSelectedDestinationSlugs() != null
                ? form.getSelectedDestinationSlugs().stream().filter(s -> s != null && !s.isBlank()).distinct().toList()
                : List.of();
        if (form.isExploreEnabled() || !cleanDestSlugs.isEmpty()) {
            PatientTravelPlan plan = buildTravelPlan(form, req, cleanDestSlugs, selectedHospitals);
            req.setTravelPlan(plan);
        }

        PatientRequest saved = patientRequestRepository.save(req);

        String treatmentLabel = saved.getTreatment() != null ? saved.getTreatment().getName() : "General Inquiry";
        eventPublisher.publishEvent(new PatientRequestCreatedEvent(
                saved.getId(),
                saved.getName(),
                saved.getCountry(),
                treatmentLabel,
                saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : ""
        ));

        return saved;
    }

    private PatientTravelPlan buildTravelPlan(
            QuoteRequestForm form,
            PatientRequest req,
            List<String> cleanDestSlugs,
            List<Hospital> selectedHospitals) {
        PatientTravelPlan plan = new PatientTravelPlan();
        plan.setExploreEnabled(true);
        plan.setPrimaryHospitalSlug(!selectedHospitals.isEmpty() ? selectedHospitals.get(0).getSlug() : null);

        String citySlug = form.getCitySlug();
        if ((citySlug == null || citySlug.isBlank()) && !selectedHospitals.isEmpty() && selectedHospitals.get(0).getCity() != null) {
            citySlug = selectedHospitals.get(0).getCity().getSlug();
        }
        plan.setCitySlug(citySlug);
        plan.setTreatmentStartDate(form.getTreatmentStartDate());
        plan.setTreatmentEndDate(form.getTreatmentEndDate());
        plan.setSightseeingStartDate(form.getSightseeingStartDate());
        plan.setSightseeingEndDate(form.getSightseeingEndDate());

        int travellers = form.getTravellerCount() != null && form.getTravellerCount() >= 1 ? form.getTravellerCount() : 1;
        int companions = form.getCompanionCount() != null && form.getCompanionCount() >= 0 ? form.getCompanionCount() : 0;
        plan.setTravellerCount(travellers);
        plan.setCompanionCount(companions);

        TravelTier accomTier = TravelTier.fromName(form.getAccommodationTier());
        TravelTier budgetTier = TravelTier.fromName(form.getBudgetTier());
        plan.setAccommodationTier(accomTier);
        plan.setBudgetTier(budgetTier);

        String travelCurr = (form.getTravelCurrency() != null && !form.getTravelCurrency().isBlank())
                ? CurrencyService.normalizeCurrency(form.getTravelCurrency())
                : req.getCurrency();
        plan.setSelectedCurrency(travelCurr);
        plan.setTravelPreferences(form.getTravelPreferences() != null ? form.getTravelPreferences().trim() : null);

        List<ItineraryDayDto> parsedDays = exploreIndiaService.parseItineraryJson(form.getItineraryJson());
        ScheduleValidationResult validation = exploreIndiaService.validateAndNormalizeItinerary(
                form.getTreatmentStartDate(),
                form.getTreatmentEndDate(),
                form.getSightseeingStartDate(),
                form.getSightseeingEndDate(),
                parsedDays);
        plan.setProvisionalSchedule(validation.provisional());

        TravelBudgetResponse computedBudget = exploreIndiaService.calculateBudget(
                new TravelBudgetRequest(
                        citySlug,
                        plan.getPrimaryHospitalSlug(),
                        travelCurr,
                        budgetTier.name(),
                        accomTier.name(),
                        travellers,
                        companions,
                        req.getDays(),
                        cleanDestSlugs,
                        null
                ),
                "en"
        );
        plan.setEstimatedMinInr(form.getEstimatedTourismMinInr() != null ? form.getEstimatedTourismMinInr() : computedBudget.totalMinInr());
        plan.setEstimatedMaxInr(form.getEstimatedTourismMaxInr() != null ? form.getEstimatedTourismMaxInr() : computedBudget.totalMaxInr());
        plan.setEstimatedPerPersonMinInr(computedBudget.perPersonMinInr());
        plan.setEstimatedPerPersonMaxInr(computedBudget.perPersonMaxInr());
        plan.setEstimatedDailyMinInr(computedBudget.dailyMinInr());
        plan.setEstimatedDailyMaxInr(computedBudget.dailyMaxInr());

        try {
            plan.setSelectedDestinationsJson(objectMapper.writeValueAsString(cleanDestSlugs));
            String breakdownJson = (form.getBudgetBreakdownJson() != null && !form.getBudgetBreakdownJson().isBlank())
                    ? form.getBudgetBreakdownJson()
                    : objectMapper.writeValueAsString(computedBudget.breakdown());
            plan.setBudgetBreakdownJson(breakdownJson);
            plan.setItineraryJson(objectMapper.writeValueAsString(validation.normalizedDays()));
        } catch (Exception ex) {
            // Keep persisted core scalar travel plan fields even if JSON serialization fails
        }
        return plan;
    }
}
