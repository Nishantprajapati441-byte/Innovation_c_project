package com.carejourney.controller;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.AdminMapHospitalDto;
import com.carejourney.dto.CitySuggestionDto;
import com.carejourney.dto.NearbyStaysResponse;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.repository.CityRepository;
import com.carejourney.service.AdminHospitalService;
import com.carejourney.service.CityDiscoveryService;
import com.carejourney.service.GeoapifyPlacesService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

/**
 * Serves the ROLE_ADMIN interactive hospital map dashboard (/admin/map) and
 * reuses {@link GeoapifyPlacesService} (with PlacesCache + CreditGuard) so admins
 * can inspect nearby accommodation around hospitals with valid coordinates.
 */
@Controller
@RequestMapping("/admin/map")
public class AdminMapController {

    public record AdminMapSearchPayload(
            List<AdminMapHospitalDto> hospitals,
            int totalCount,
            long withCoordsCount,
            long publishedCount,
            long draftCount,
            long withoutCoordsCount
    ) {}

    private final AdminHospitalService adminHospitalService;
    private final CityRepository cityRepository;
    private final GeoapifyPlacesService geoapifyPlacesService;
    private final CityDiscoveryService cityDiscoveryService;
    private final GeoapifyProperties geoapifyProperties;

    public AdminMapController(
            AdminHospitalService adminHospitalService,
            CityRepository cityRepository,
            GeoapifyPlacesService geoapifyPlacesService,
            CityDiscoveryService cityDiscoveryService,
            GeoapifyProperties geoapifyProperties) {
        this.adminHospitalService = adminHospitalService;
        this.cityRepository = cityRepository;
        this.geoapifyPlacesService = geoapifyPlacesService;
        this.cityDiscoveryService = cityDiscoveryService;
        this.geoapifyProperties = geoapifyProperties;
    }

    @GetMapping
    public String adminMapPage(
            @RequestParam(required = false) Long cityId,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String q,
            Model model) {

        String resolvedCityName = city;
        if ((resolvedCityName == null || resolvedCityName.isBlank()) && cityId != null) {
            resolvedCityName = cityRepository.findById(cityId).map(c -> c.getName()).orElse(null);
        }

        List<AdminMapHospitalDto> filtered = adminHospitalService.findHospitalsForAdminCityMap(
                resolvedCityName, null, null, null, null, null, null, q);

        long withCoordsCount = filtered.stream().filter(AdminMapHospitalDto::hasValidCoordinates).count();
        long withoutCoordsCount = filtered.size() - withCoordsCount;
        long publishedCount = filtered.stream().filter(h -> h.status() == HospitalStatus.PUBLISHED).count();
        long draftCount = filtered.size() - publishedCount;

        model.addAttribute("hospitals", filtered);
        model.addAttribute("selectedCityName", resolvedCityName != null ? resolvedCityName : "");
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("totalCount", filtered.size());
        model.addAttribute("withCoordsCount", withCoordsCount);
        model.addAttribute("withoutCoordsCount", withoutCoordsCount);
        model.addAttribute("publishedCount", publishedCount);
        model.addAttribute("draftCount", draftCount);
        model.addAttribute("nearbyStaysFeatureEnabled",
                geoapifyProperties.isEnabled() && geoapifyProperties.getPlaces().isEnabled());
        model.addAttribute("nearbyStaysDefaultRadiusKm", geoapifyProperties.getPlaces().getDefaultRadiusKm());
        model.addAttribute("nearbyStaysRadiusOptions", GeoapifyPlacesService.SUPPORTED_RADII_KM);
        return "admin/map";
    }

    @GetMapping("/cities/autocomplete")
    @ResponseBody
    public ResponseEntity<List<CitySuggestionDto>> autocompleteCities(
            @RequestParam(name = "q", required = false) String q) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cityDiscoveryService.autocompleteCities(q));
    }

    @GetMapping("/search")
    @ResponseBody
    public ResponseEntity<AdminMapSearchPayload> searchAdminMapHospitals(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) BigDecimal lat,
            @RequestParam(required = false) BigDecimal lon,
            @RequestParam(required = false) BigDecimal minLat,
            @RequestParam(required = false) BigDecimal maxLat,
            @RequestParam(required = false) BigDecimal minLon,
            @RequestParam(required = false) BigDecimal maxLon,
            @RequestParam(required = false) String q) {

        List<AdminMapHospitalDto> filtered = adminHospitalService.findHospitalsForAdminCityMap(
                city, lat, lon, minLat, maxLat, minLon, maxLon, q);

        long withCoords = filtered.stream().filter(AdminMapHospitalDto::hasValidCoordinates).count();
        long withoutCoords = filtered.size() - withCoords;
        long published = filtered.stream().filter(h -> h.status() == HospitalStatus.PUBLISHED).count();
        long draft = filtered.size() - published;

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new AdminMapSearchPayload(filtered, filtered.size(), withCoords, published, draft, withoutCoords));
    }

    @GetMapping("/hospitals/{id}/nearby-stays")
    @ResponseBody
    public ResponseEntity<NearbyStaysResponse> inspectNearbyStays(
            @PathVariable Long id,
            @RequestParam(required = false) Integer radiusKm) {

        Hospital hospital = adminHospitalService.findHospitalById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hospital not found"));

        if (!AdminMapHospitalDto.isValidCoordinatePair(hospital.getLatitude(), hospital.getLongitude())) {
            int radius = radiusKm != null ? radiusKm : geoapifyProperties.getPlaces().getDefaultRadiusKm();
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(new NearbyStaysResponse(
                            hospital.getSlug(),
                            hospital.getName(),
                            false,
                            null,
                            null,
                            radius,
                            GeoapifyPlacesService.SUPPORTED_RADII_KM,
                            false,
                            false,
                            List.of(),
                            "Hospital does not have valid saved coordinates for nearby accommodation lookup."));
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(geoapifyPlacesService.findNearbyStays(hospital, radiusKm));
    }
}
