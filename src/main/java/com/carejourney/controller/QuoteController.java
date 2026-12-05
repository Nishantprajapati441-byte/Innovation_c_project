package com.carejourney.controller;

import com.carejourney.dto.QuoteRequestForm;
import com.carejourney.entity.Region;
import com.carejourney.entity.TravelTier;
import com.carejourney.service.CountryRegionMapper;
import com.carejourney.service.ExploreIndiaService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.QuoteService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * Handles displaying and submitting the public patient quote request form,
 * including searchable ISO countries, up to 3 preferred hospitals, and medical report upload.
 */
@Controller
@RequestMapping("/quote")
public class QuoteController {

    public static final List<String> ADDON_OPTIONS = List.of(
            "Hotel / Recovery Stay",
            "Serviced Apartment",
            "Airport Pickup (Standard)",
            "Wheelchair-Friendly Airport Transfer",
            "In-City Sightseeing Tour (Light / Moderate)",
            "Out-of-City Excursion",
            "Companion Tour for Family Member",
            "Medical Interpreter & Halal / Custom Meals"
    );

    private final QuoteService quoteService;
    private final HospitalService hospitalService;
    private final RegionService regionService;
    private final CountryRegionMapper countryRegionMapper;
    private final ExploreIndiaService exploreIndiaService;

    public QuoteController(
            QuoteService quoteService,
            HospitalService hospitalService,
            RegionService regionService,
            CountryRegionMapper countryRegionMapper,
            ExploreIndiaService exploreIndiaService) {
        this.quoteService = quoteService;
        this.hospitalService = hospitalService;
        this.regionService = regionService;
        this.countryRegionMapper = countryRegionMapper;
        this.exploreIndiaService = exploreIndiaService;
    }

    @GetMapping
    public String showForm(
            @RequestParam(required = false) String hospital,
            @RequestParam(required = false) String externalHospital,
            @RequestParam(required = false) String treatment,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Boolean explore,
            HttpServletRequest request,
            Model model) {

        if (!model.containsAttribute("quoteForm")) {
            QuoteRequestForm form = new QuoteRequestForm();
            form.setRegionCode(regionService.resolveRegion(request).getCode());
            if (city != null && !city.isBlank()) {
                form.setCitySlug(city.trim());
            }
            if (hospital != null && !hospital.isBlank()) {
                form.setPreferredHospitalSlugs(List.of(hospital.trim()));
            }
            if (externalHospital != null && !externalHospital.isBlank()) {
                form.setExternalHospitalPreference(externalHospital.trim());
            }
            if (treatment != null && !treatment.isBlank()) {
                form.setTreatmentSlug(treatment.trim());
            }
            if (Boolean.TRUE.equals(explore)) {
                form.setExploreEnabled(true);
            }
            model.addAttribute("quoteForm", form);
        }
        populateOptions(model, request);
        return "public/quote";
    }

    @PostMapping
    public String submitForm(
            @Valid @ModelAttribute("quoteForm") QuoteRequestForm form,
            BindingResult bindingResult,
            @RequestParam(value = "reportFile", required = false) MultipartFile reportFile,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {

        if (form.getWebsite() != null && !form.getWebsite().isBlank()) {
            redirectAttributes.addFlashAttribute("quoteSuccess", true);
            return "redirect:/quote";
        }

        if (bindingResult.hasErrors()) {
            populateOptions(model, request);
            return "public/quote";
        }

        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);

        try {
            quoteService.submitQuote(form, reportFile, region, currency);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("uploadError", ex.getMessage());
            populateOptions(model, request);
            return "public/quote";
        }

        redirectAttributes.addFlashAttribute("quoteSuccess", true);
        return "redirect:/quote";
    }

    private void populateOptions(Model model, HttpServletRequest request) {
        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);
        QuoteRequestForm form = (QuoteRequestForm) model.getAttribute("quoteForm");
        String citySlug = form != null ? form.getCitySlug() : null;
        java.util.Locale locale = LocaleContextHolder.getLocale();
        model.addAttribute("neighbourCountries", countryRegionMapper.getNeighbourCountries(locale));
        model.addAttribute("countries", countryRegionMapper.getAllCountries(locale));
        model.addAttribute("regions", Region.values());
        model.addAttribute("publishedCities", hospitalService.getPublishedCities());
        model.addAttribute("treatments", hospitalService.getAllTreatments());
        model.addAttribute("groupedTreatments", hospitalService.getGroupedTreatments());
        model.addAttribute("transplantNotice", HospitalService.TRANSPLANT_LEGAL_NOTICE);
        model.addAttribute("initialHospitalOptions", hospitalService.getHospitalOptions(citySlug, form != null ? form.getTreatmentSlug() : null, currency));
        model.addAttribute("addonOptions", hospitalService.getQuoteAddonOptions(citySlug, currency));

        String resolvedCity = (citySlug != null && !citySlug.isBlank()) ? citySlug : "delhi";
        model.addAttribute("exploreDestinations", exploreIndiaService.findDestinations(resolvedCity, null, locale.getLanguage()));
        model.addAttribute("travelTiers", TravelTier.values());
    }
}
