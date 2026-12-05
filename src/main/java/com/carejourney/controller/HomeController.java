package com.carejourney.controller;

import com.carejourney.entity.Region;
import com.carejourney.entity.Treatment;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

/**
 * Serves the public CareJourney India home page with region/currency controls,
 * top treatments, how-it-works steps, and city-first finder jump.
 */
@Controller
public class HomeController {

    private final HospitalService hospitalService;
    private final CurrencyService currencyService;
    private final RegionService regionService;

    public HomeController(
            HospitalService hospitalService,
            CurrencyService currencyService,
            RegionService regionService) {
        this.hospitalService = hospitalService;
        this.currencyService = currencyService;
        this.regionService = regionService;
    }

    public record HomeTreatmentCard(
            String slug,
            String name,
            String formattedConverted,
            String formattedInr,
            String imagePath
    ) {}

    @GetMapping("/")
    public String home(HttpServletRequest request, Model model) {
        Region region = regionService.resolveRegion(request);
        String currency = regionService.resolveCurrency(request, region);
        String lang = LocaleContextHolder.getLocale().getLanguage();

        List<Treatment> treatments = hospitalService.getAllTreatments();
        List<HomeTreatmentCard> topTreatments = treatments.stream()
                .filter(t -> !t.isTransplant())
                .map(t -> {
                    Integer minInr = hospitalService.findCheapestPublishedPriceInr(t.getId());
                    if (minInr == null) {
                        return null;
                    }
                    long conv = currencyService.convertInr(minInr, currency);
                    return new HomeTreatmentCard(
                            t.getSlug(),
                            t.getLocalizedName(lang),
                            currencyService.formatAmount(conv, currency),
                            currencyService.formatInr(minInr),
                            resolveTreatmentVisual(t.getSlug())
                    );
                })
                .filter(java.util.Objects::nonNull)
                .limit(8)
                .toList();

        model.addAttribute("publishedCities", hospitalService.getPublishedCities());
        model.addAttribute("cityHubs", hospitalService.getPublishedCityHubs());
        model.addAttribute("topTreatments", topTreatments);
        treatments.stream()
                .filter(t -> !t.isTransplant())
                .map(t -> hospitalService.buildCostComparison(t.getSlug(), region, currency, lang))
                .filter(java.util.Optional::isPresent)
                .map(java.util.Optional::get)
                .findFirst()
                .ifPresent(c -> model.addAttribute("sampleComparison", c));
        return "public/home";
    }

    private static String resolveTreatmentVisual(String slug) {
        if (slug == null) {
            return "/images/treatments/general-care.svg";
        }
        String s = slug.toLowerCase();
        if (s.contains("heart") || s.contains("card") || s.contains("angio")) {
            return "/images/treatments/cardiology.svg";
        }
        if (s.contains("knee") || s.contains("hip") || s.contains("spine") || s.contains("ortho") || s.contains("joint")) {
            return "/images/treatments/orthopedics.svg";
        }
        return "/images/treatments/general-care.svg";
    }
}
