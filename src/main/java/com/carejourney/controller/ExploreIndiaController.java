package com.carejourney.controller;

import com.carejourney.dto.*;
import com.carejourney.entity.DestinationCategory;
import com.carejourney.entity.Region;
import com.carejourney.entity.TravelTier;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.ExploreIndiaService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Serves CareJourney Explore India discovery, interactive budget estimation,
 * medical schedule validation, and cached Geoapify driving routes.
 */
@Controller
public class ExploreIndiaController {

    public record ExploreDataPayload(
            ExploreIndiaService.HospitalContext context,
            List<ExploreDestinationDto> destinations
    ) {}

    public record ScheduleValidateRequest(
            LocalDate treatmentStartDate,
            LocalDate treatmentEndDate,
            LocalDate sightseeingStartDate,
            LocalDate sightseeingEndDate,
            List<ItineraryDayDto> days
    ) {}

    private final ExploreIndiaService exploreService;
    private final HospitalService hospitalService;
    private final RegionService regionService;
    private final CurrencyService currencyService;

    public ExploreIndiaController(
            ExploreIndiaService exploreService,
            HospitalService hospitalService,
            RegionService regionService,
            CurrencyService currencyService) {
        this.exploreService = exploreService;
        this.hospitalService = hospitalService;
        this.regionService = regionService;
        this.currencyService = currencyService;
    }

    @GetMapping("/explore-india")
    public String explorePage(
            @RequestParam(required = false) String hospital,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String currency,
            HttpServletRequest request,
            Model model) {

        String lang = LocaleContextHolder.getLocale().getLanguage();
        Region region = regionService.resolveRegion(request);
        String resolvedCurrency = (currency != null && !currency.isBlank())
                ? CurrencyService.normalizeCurrency(currency)
                : regionService.resolveCurrency(request, region);

        ExploreIndiaService.HospitalContext context = exploreService.resolveHospitalContext(hospital, city);
        List<ExploreDestinationDto> destinations = exploreService.findDestinations(context.citySlug(), null, lang);

        Set<String> budgetCurrencies = new LinkedHashSet<>(List.of("INR", "USD", "EUR", "GBP"));
        budgetCurrencies.addAll(regionService.getAvailableCurrencies(region));

        TravelBudgetResponse initialBudget = exploreService.calculateBudget(
                new TravelBudgetRequest(
                        context.citySlug(),
                        context.hospitalSlug(),
                        resolvedCurrency,
                        TravelTier.STANDARD.name(),
                        TravelTier.STANDARD.name(),
                        1,
                        1,
                        7,
                        List.of(),
                        null
                ),
                lang
        );

        model.addAttribute("exploreContext", context);
        model.addAttribute("destinations", destinations);
        model.addAttribute("destinationCategories", DestinationCategory.values());
        model.addAttribute("publishedCities", hospitalService.getPublishedCities());
        model.addAttribute("publishedHospitals", hospitalService.getHospitalOptions(null, null, resolvedCurrency));
        model.addAttribute("budgetCurrencies", budgetCurrencies);
        model.addAttribute("selectedBudgetCurrency", resolvedCurrency);
        model.addAttribute("initialBudget", initialBudget);
        model.addAttribute("travelTiers", TravelTier.values());
        model.addAttribute("ratesUpdatedAtDisplay", currencyService.getLastUpdatedDisplay());
        return "public/explore-india";
    }

    @GetMapping("/api/explore/destinations")
    @ResponseBody
    public ResponseEntity<ExploreDataPayload> getDestinationsApi(
            @RequestParam(required = false) String hospital,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String category) {

        String lang = LocaleContextHolder.getLocale().getLanguage();
        ExploreIndiaService.HospitalContext context = exploreService.resolveHospitalContext(hospital, city);
        List<ExploreDestinationDto> destinations = exploreService.findDestinations(context.citySlug(), category, lang);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ExploreDataPayload(context, destinations));
    }

    @PostMapping("/api/explore/budget")
    @ResponseBody
    public ResponseEntity<TravelBudgetResponse> calculateBudgetApi(@RequestBody TravelBudgetRequest body) {
        String lang = LocaleContextHolder.getLocale().getLanguage();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(exploreService.calculateBudget(body, lang));
    }

    @GetMapping("/api/explore/route")
    @ResponseBody
    public ResponseEntity<ExploreRouteDto> getRouteApi(
            @RequestParam BigDecimal fromLat,
            @RequestParam BigDecimal fromLon,
            @RequestParam BigDecimal toLat,
            @RequestParam BigDecimal toLon) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(exploreService.fetchRoute(fromLat, fromLon, toLat, toLon));
    }

    @PostMapping("/api/explore/validate-schedule")
    @ResponseBody
    public ResponseEntity<ScheduleValidationResult> validateScheduleApi(@RequestBody ScheduleValidateRequest body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(exploreService.validateAndNormalizeItinerary(
                        body.treatmentStartDate(),
                        body.treatmentEndDate(),
                        body.sightseeingStartDate(),
                        body.sightseeingEndDate(),
                        body.days()
                ));
    }
}
