package com.carejourney.controller;

import com.carejourney.entity.AuditAction;
import com.carejourney.entity.Region;
import com.carejourney.entity.SupportedCountry;
import com.carejourney.repository.SupportedCountryRepository;
import com.carejourney.service.AdminAuditService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Locale;

/**
 * Admin management controller for Supported Countries (/admin/countries),
 * allowing admins to enable/disable countries and change their assigned region.
 */
@Controller
@RequestMapping("/admin/countries")
public class AdminCountryController {

    private final SupportedCountryRepository supportedCountryRepository;
    private final AdminAuditService auditService;

    public AdminCountryController(
            SupportedCountryRepository supportedCountryRepository,
            AdminAuditService auditService) {
        this.supportedCountryRepository = supportedCountryRepository;
        this.auditService = auditService;
    }

    @GetMapping
    public String listCountries(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String region,
            Model model) {
        String search = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        Region regionFilter = (region != null && !region.isBlank()) ? Region.fromCode(region) : null;

        List<SupportedCountry> countries = supportedCountryRepository.findAllByOrderByNameAsc().stream()
                .filter(c -> regionFilter == null || c.getRegion() == regionFilter)
                .filter(c -> search.isEmpty()
                        || c.getName().toLowerCase(Locale.ROOT).contains(search)
                        || c.getCode().toLowerCase(Locale.ROOT).contains(search))
                .toList();

        model.addAttribute("countries", countries);
        model.addAttribute("regions", Region.values());
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("region", region != null ? region : "");
        return "admin/countries";
    }

    @PostMapping("/{code}/update")
    public String updateCountry(
            @PathVariable String code,
            @RequestParam Region region,
            @RequestParam(defaultValue = "false") boolean enabled,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String filterRegion,
            RedirectAttributes ra) {

        SupportedCountry country = supportedCountryRepository.findById(code.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new IllegalArgumentException("Country not found: " + code));
        country.setRegion(region);
        country.setEnabled(enabled);
        supportedCountryRepository.save(country);

        auditService.record(
                AuditAction.UPDATE,
                "SupportedCountry",
                null,
                "Country " + country.getCode() + " (" + country.getName() + "): region="
                        + region.name() + ", enabled=" + enabled
        );
        ra.addFlashAttribute("countrySuccess",
                "Updated " + country.getName() + " (" + country.getCode() + ").");
        if (q != null && !q.isBlank()) ra.addAttribute("q", q);
        if (filterRegion != null && !filterRegion.isBlank()) ra.addAttribute("region", filterRegion);
        return "redirect:/admin/countries";
    }
}
