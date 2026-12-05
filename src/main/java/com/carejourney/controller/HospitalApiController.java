package com.carejourney.controller;

import com.carejourney.dto.*;
import com.carejourney.entity.Region;
import com.carejourney.repository.CityRepository;
import com.carejourney.service.CityDiscoveryService;
import com.carejourney.service.GeoapifyPlacesService;
import com.carejourney.service.HospitalService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/**
 * Public REST API consumed by vanilla JavaScript for the city-first hospital finder,
 * 20-second live refresh, cost-savings comparison, and city tourism add-ons.
 */
@RestController
@RequestMapping("/api")
public class HospitalApiController {

    private final HospitalService hospitalService;
    private final RegionService regionService;
    private final CityRepository cityRepository;
    private final GeoapifyPlacesService geoapifyPlacesService;
    private final CityDiscoveryService cityDiscoveryService;

    public HospitalApiController(
            HospitalService hospitalService,
            RegionService regionService,
            CityRepository cityRepository,
            GeoapifyPlacesService geoapifyPlacesService,
            CityDiscoveryService cityDiscoveryService) {
        this.hospitalService = hospitalService;
        this.regionService = regionService;
        this.cityRepository = cityRepository;
        this.geoapifyPlacesService = geoapifyPlacesService;
        this.cityDiscoveryService = cityDiscoveryService;
    }

    @GetMapping("/hospitals")
    public ResponseEntity<?> getHospitalsByCity(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String treatment,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String currency,
            HttpServletRequest request) {

        if (city == null || city.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(java.util.Map.of("message", "Select a city to see hospitals, prices and categories."));
        }

        Region region = regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, region);
        String lang = LocaleContextHolder.getLocale().getLanguage();

        return hospitalService.findHospitalsForCity(city.trim(), treatment, category, q, region, activeCurrency, lang)
                .<ResponseEntity<?>>map(body -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(body))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/hospitals/options")
    public ResponseEntity<List<HospitalOptionDto>> getHospitalOptions(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String treatment,
            @RequestParam(required = false) String currency,
            HttpServletRequest request) {

        Region region = regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, region);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(hospitalService.getHospitalOptions(city, treatment, activeCurrency));
    }

    @GetMapping("/comparison")
    public ResponseEntity<CostComparisonDto> getComparison(
            @RequestParam String treatment,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String currency,
            HttpServletRequest request) {

        Region resolvedRegion = (region != null && !region.isBlank())
                ? Region.fromCode(region)
                : regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, resolvedRegion);
        String lang = LocaleContextHolder.getLocale().getLanguage();

        return hospitalService.buildCostComparison(treatment, resolvedRegion, activeCurrency, lang)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/tourism")
    public ResponseEntity<TourismCityDto> getTourism(
            @RequestParam String city,
            @RequestParam(required = false) String currency,
            HttpServletRequest request) {

        Region region = regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, region);

        return cityRepository.findBySlug(city.trim())
                .map(c -> ResponseEntity.ok(hospitalService.buildTourismForCity(c, activeCurrency)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/addons")
    public ResponseEntity<List<String>> getQuoteAddons(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String currency,
            HttpServletRequest request) {

        Region region = regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, region);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(hospitalService.getQuoteAddonOptions(city, activeCurrency));
    }

    @GetMapping("/hospitals/{slug}/nearby-stays")
    public ResponseEntity<NearbyStaysResponse> getNearbyStays(
            @PathVariable String slug,
            @RequestParam(required = false) Integer radiusKm) {

        return hospitalService.getPublishedHospitalBySlug(slug)
                .map(hospital -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(geoapifyPlacesService.findNearbyStays(hospital, radiusKm)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/public/cities/autocomplete")
    public ResponseEntity<List<CitySuggestionDto>> autocompletePublicCities(
            @RequestParam(name = "q", required = false) String q) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cityDiscoveryService.autocompleteCities(q));
    }

    @GetMapping("/hospitals/discover")
    public ResponseEntity<CityHospitalDiscoveryResponse> discoverCityHospitals(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) BigDecimal lat,
            @RequestParam(required = false) BigDecimal lon,
            @RequestParam(required = false) String treatment,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Integer radiusKm,
            HttpServletRequest request) {

        if ((city == null || city.isBlank()) && (lat == null || lon == null)) {
            return ResponseEntity.badRequest().build();
        }

        Region region = regionService.resolveRegion(request);
        String activeCurrency = (currency != null && !currency.isBlank())
                ? currency
                : regionService.resolveCurrency(request, region);
        String lang = LocaleContextHolder.getLocale().getLanguage();

        String citySlug = null;
        String resolvedName = city != null ? city.trim() : "";
        BigDecimal resolvedLat = lat;
        BigDecimal resolvedLon = lon;
        BigDecimal minLat = null, maxLat = null, minLon = null, maxLon = null;

        if (city != null && !city.isBlank()) {
            var dbCity = cityRepository.findBySlug(city.trim().toLowerCase());
            if (dbCity.isPresent()) {
                citySlug = dbCity.get().getSlug();
                resolvedName = dbCity.get().getName();
            }
            var suggestions = cityDiscoveryService.autocompleteCities(resolvedName.isBlank() ? city.trim() : resolvedName);
            if (!suggestions.isEmpty()) {
                CitySuggestionDto first = suggestions.get(0);
                if (resolvedLat == null || resolvedLon == null) {
                    resolvedLat = first.latitude();
                    resolvedLon = first.longitude();
                }
                minLat = first.minLat();
                maxLat = first.maxLat();
                minLon = first.minLon();
                maxLon = first.maxLon();
                if (citySlug == null) {
                    citySlug = first.careJourneyCitySlug();
                }
                if (resolvedName.isBlank()) {
                    resolvedName = first.name();
                }
            }
        }

        List<HospitalFinderResponse.HospitalItemDto> verifiedHospitals = List.of();
        if (citySlug != null && !citySlug.isBlank()) {
            verifiedHospitals = hospitalService
                    .findHospitalsForCity(citySlug, treatment, category, q, region, activeCurrency, lang)
                    .map(HospitalFinderResponse::hospitals)
                    .orElse(List.of());
        }

        CityDiscoveryService.HospitalSearchOutcome extOutcome = (resolvedLat != null && resolvedLon != null)
                ? cityDiscoveryService.discoverHospitalsNearCity(resolvedLat, resolvedLon, resolvedName, radiusKm)
                : new CityDiscoveryService.HospitalSearchOutcome(false, false, false, List.of(),
                "Select a city suggestion to search external Geoapify hospital places.");

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new CityHospitalDiscoveryResponse(
                        city,
                        resolvedName,
                        resolvedLat,
                        resolvedLon,
                        minLat,
                        maxLat,
                        minLon,
                        maxLon,
                        verifiedHospitals,
                        extOutcome.hospitals(),
                        extOutcome.available(),
                        extOutcome.cached(),
                        extOutcome.quotaExceeded(),
                        extOutcome.errorMessage(),
                        CityDiscoveryService.EXTERNAL_DISCLAIMER
                ));
    }
}
