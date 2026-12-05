package com.carejourney.controller;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.HospitalPrice;
import com.carejourney.dto.TourismCityDto;
import com.carejourney.entity.*;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.GeoapifyPlacesService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

/**
 * Serves the city-first hospital finder, hospital detail page, treatments,
 * cities & tourism directory, visa guide, FAQ, contact, privacy, and terms pages.
 */
@Controller
public class PublicPagesController {

    private final HospitalService hospitalService;
    private final CurrencyService currencyService;
    private final RegionService regionService;
    private final GeoapifyProperties geoapifyProperties;

    public PublicPagesController(
            HospitalService hospitalService,
            CurrencyService currencyService,
            RegionService regionService,
            GeoapifyProperties geoapifyProperties) {
        this.hospitalService = hospitalService;
        this.currencyService = currencyService;
        this.regionService = regionService;
        this.geoapifyProperties = geoapifyProperties;
    }

    public record TreatmentOverview(
            Treatment treatment,
            String localizedName,
            String categoryLabel,
            boolean transplant,
            boolean priceOnRequest,
            String cheapestConverted,
            String cheapestInr
    ) {}

    public record CityTourismSummary(
            City city,
            TourismCityDto tourism
    ) {}

    public record HospitalTreatmentView(
            String treatmentName,
            String treatmentSlug,
            String convertedPrice,
            String inrPrice,
            boolean priceOnRequest,
            String sourceNote,
            boolean samplePrice,
            boolean stale,
            String lastUpdatedDate,
            boolean transplant,
            Integer stayDays,
            Integer recoveryDays
    ) {}

    public record StayView(
            String name,
            String typeLabel,
            String distanceKm,
            String pricePerNightConverted,
            String pricePerNightInr
    ) {}

    @GetMapping("/hospitals")
    public String hospitalFinder(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String treatment,
            @RequestParam(required = false) String category,
            Model model) {

        model.addAttribute("publishedCities", hospitalService.getPublishedCities());
        model.addAttribute("treatments", hospitalService.getAllTreatments());
        model.addAttribute("groupedTreatments", hospitalService.getGroupedTreatments());
        model.addAttribute("selectedCity", city != null ? city : "");
        model.addAttribute("selectedTreatment", treatment != null ? treatment : "");
        model.addAttribute("selectedCategory", category != null ? category : "");
        return "public/hospitals";
    }

    @GetMapping("/hospitals/{slug}")
    public String hospitalDetail(
            @PathVariable String slug,
            HttpServletRequest request,
            Model model) {

        Hospital hospital = hospitalService.getPublishedHospitalBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hospital not found"));

        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);
        String lang = LocaleContextHolder.getLocale().getLanguage();
        Set<String> highlightKeys = regionService.getMeta(region).highlightFacilities();

        List<HospitalTreatmentView> treatmentRows = hospitalService.getPricesForHospital(hospital.getId()).stream()
                .map(hp -> {
                    HospitalService.PriceDisplay display = hospitalService.formatPriceDisplay(
                            hp.priceInr(), hp.priceMaxInr(), hp.priceOnRequest(), currency);
                    String updated = hp.lastUpdatedAt() != null
                            ? hp.lastUpdatedAt().toLocalDate().toString()
                            : "";
                    String localizedTreatmentName = "fr".equalsIgnoreCase(lang)
                            ? hp.treatmentNameFr()
                            : ("ar".equalsIgnoreCase(lang) ? hp.treatmentNameAr() : hp.treatmentName());
                    return new HospitalTreatmentView(
                            localizedTreatmentName,
                            hp.treatmentSlug(),
                            display.formattedConverted(),
                            display.formattedInr(),
                            display.priceOnRequest(),
                            hp.sourceNote(),
                            hp.samplePrice(),
                            hp.stale(),
                            updated,
                            hp.transplant(),
                            hp.stayDays(),
                            hp.recoveryDays()
                    );
                })
                .toList();
        boolean hasTransplantTreatments = treatmentRows.stream().anyMatch(HospitalTreatmentView::transplant);

        List<StayView> nearbyStays = hospitalService.getStaysForHospitalOrCity(hospital).stream()
                .map(s -> {
                    long conv = currencyService.convertInr(s.getPricePerNightInr(), currency);
                    return new StayView(
                            s.getName(),
                            s.getType() == StayType.SERVICED_APARTMENT ? "Serviced Apartment" : "Hotel",
                            s.getDistanceKm().toPlainString(),
                            currencyService.formatAmount(conv, currency),
                            currencyService.formatInr(s.getPricePerNightInr())
                    );
                })
                .toList();

        TourismCityDto cityTourism = hospitalService.buildTourismForCity(hospital.getCity(), currency);
        String publicAddress = (hospital.getFormattedAddress() != null && !hospital.getFormattedAddress().isBlank())
                ? hospital.getFormattedAddress()
                : hospital.getAddress();
        boolean hasHospitalCoordinates = hospital.getLatitude() != null && hospital.getLongitude() != null;
        boolean nearbyStaysFeatureEnabled = geoapifyProperties.isEnabled() && geoapifyProperties.getPlaces().isEnabled();

        model.addAttribute("hospital", hospital);
        model.addAttribute("hospitalPublicAddress", publicAddress);
        model.addAttribute("hasHospitalCoordinates", hasHospitalCoordinates);
        model.addAttribute("nearbyStaysFeatureEnabled", nearbyStaysFeatureEnabled);
        model.addAttribute("nearbyStaysDefaultRadiusKm", geoapifyProperties.getPlaces().getDefaultRadiusKm());
        model.addAttribute("nearbyStaysRadiusOptions", GeoapifyPlacesService.SUPPORTED_RADII_KM);
        model.addAttribute("treatmentRows", treatmentRows);
        model.addAttribute("hasTransplantTreatments", hasTransplantTreatments);
        model.addAttribute("transplantNotice", HospitalService.TRANSPLANT_LEGAL_NOTICE);
        model.addAttribute("nearbyStays", nearbyStays);
        model.addAttribute("cityTourism", cityTourism);
        model.addAttribute("highlightKeys", highlightKeys);
        return "public/hospital-detail";
    }

    @GetMapping("/treatments")
    public String treatmentsPage(HttpServletRequest request, Model model) {
        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);
        String lang = LocaleContextHolder.getLocale().getLanguage();

        List<TreatmentOverview> items = hospitalService.getAllTreatments().stream()
                .map(t -> {
                    Integer minInr = hospitalService.findCheapestPublishedPriceInr(t.getId());
                    boolean onRequest = t.isTransplant() || minInr == null;
                    HospitalService.PriceDisplay display = onRequest
                            ? new HospitalService.PriceDisplay(null, "Price on request", "", true)
                            : hospitalService.formatPriceDisplay(minInr, null, false, currency);
                    return new TreatmentOverview(
                            t,
                            t.getLocalizedName(lang),
                            t.getCategory().getLocalizedLabel(lang),
                            t.isTransplant(),
                            display.priceOnRequest(),
                            display.formattedConverted(),
                            display.formattedInr()
                    );
                })
                .toList();

        java.util.Map<TreatmentCategory, List<TreatmentOverview>> grouped = new java.util.LinkedHashMap<>();
        for (TreatmentOverview item : items) {
            grouped.computeIfAbsent(item.treatment().getCategory(), k -> new java.util.ArrayList<>()).add(item);
        }

        model.addAttribute("treatmentItems", items);
        model.addAttribute("groupedTreatmentItems", grouped);
        model.addAttribute("transplantNotice", HospitalService.TRANSPLANT_LEGAL_NOTICE);
        model.addAttribute("publishedCities", hospitalService.getPublishedCities());
        return "public/treatments";
    }

    @GetMapping("/cities")
    public String citiesPage(HttpServletRequest request, Model model) {
        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);

        List<CityTourismSummary> summaries = hospitalService.getPublishedCities().stream()
                .map(c -> new CityTourismSummary(c, hospitalService.buildTourismForCity(c, currency)))
                .toList();

        model.addAttribute("citySummaries", summaries);
        return "public/cities";
    }

    @GetMapping("/visa-guide")
    public String visaGuide() {
        return "public/visa-guide";
    }

    @GetMapping("/faq")
    public String faq() {
        return "public/faq";
    }

    @GetMapping("/contact")
    public String contact() {
        return "public/contact";
    }

    @GetMapping("/privacy")
    public String privacy() {
        return "public/privacy";
    }

    @GetMapping("/terms")
    public String terms() {
        return "public/terms";
    }
}
