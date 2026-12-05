package com.carejourney.controller;

import com.carejourney.entity.*;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.service.AdminCatalogService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

/**
 * Provides admin CRUD management for Cities, Treatments, City Tours,
 * Recovery Stays, and Home-Country comparison costs.
 */
@Controller
@RequestMapping("/admin/catalog")
public class AdminCatalogController {

    private final AdminCatalogService catalogService;
    private final HospitalRepository hospitalRepository;

    public AdminCatalogController(AdminCatalogService catalogService, HospitalRepository hospitalRepository) {
        this.catalogService = catalogService;
        this.hospitalRepository = hospitalRepository;
    }

    @GetMapping
    public String catalogHome(Model model) {
        model.addAttribute("cities", catalogService.allCities());
        model.addAttribute("treatments", catalogService.allTreatments());
        model.addAttribute("tours", catalogService.allTours());
        model.addAttribute("stays", catalogService.allStays());
        model.addAttribute("homeCosts", catalogService.allHomeCosts());
        model.addAttribute("hospitals", hospitalRepository.findAllByOrderByNameAsc());
        model.addAttribute("tourTypes", TourType.values());
        model.addAttribute("recoveryLevels", RecoveryLevel.values());
        model.addAttribute("stayTypes", StayType.values());
        model.addAttribute("regions", Region.values());
        model.addAttribute("treatmentCategories", TreatmentCategory.values());
        return "admin/catalog";
    }

    @PostMapping("/cities")
    public String addCity(@RequestParam String name, @RequestParam(defaultValue = "India") String country,
                          RedirectAttributes ra) {
        catalogService.saveCity(name, country);
        ra.addFlashAttribute("catalogMessage", "City saved.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/cities/{id}/toggle")
    public String toggleCity(@PathVariable Long id, RedirectAttributes ra) {
        catalogService.toggleCityActive(id);
        ra.addFlashAttribute("catalogMessage", "City status updated.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/treatments")
    public String addTreatment(@RequestParam String name,
                               @RequestParam String nameFr,
                               @RequestParam String nameAr,
                               @RequestParam(defaultValue = "ORTHOPEDIC") TreatmentCategory category,
                               RedirectAttributes ra) {
        catalogService.saveTreatment(name, nameFr, nameAr, category);
        ra.addFlashAttribute("catalogMessage", "Treatment saved.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/treatments/{id}/delete")
    public String deleteTreatment(@PathVariable Long id, RedirectAttributes ra) {
        catalogService.deleteTreatment(id);
        ra.addFlashAttribute("catalogMessage", "Treatment deleted.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/tours")
    public String addTour(
            @RequestParam Long cityId,
            @RequestParam String name,
            @RequestParam TourType type,
            @RequestParam RecoveryLevel recoveryLevel,
            @RequestParam int priceInr,
            @RequestParam(defaultValue = "true") boolean companionFriendly,
            RedirectAttributes ra) {
        catalogService.saveTour(cityId, name, type, recoveryLevel, priceInr, companionFriendly);
        ra.addFlashAttribute("catalogMessage", "City tour added.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/tours/{id}/delete")
    public String deleteTour(@PathVariable Long id, RedirectAttributes ra) {
        catalogService.deleteTour(id);
        ra.addFlashAttribute("catalogMessage", "Tour removed.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/stays")
    public String addStay(
            @RequestParam Long cityId,
            @RequestParam(required = false) Long hospitalId,
            @RequestParam String name,
            @RequestParam StayType type,
            @RequestParam int pricePerNightInr,
            @RequestParam BigDecimal distanceKm,
            RedirectAttributes ra) {
        catalogService.saveStay(cityId, hospitalId, name, type, pricePerNightInr, distanceKm);
        ra.addFlashAttribute("catalogMessage", "Stay added.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/stays/{id}/delete")
    public String deleteStay(@PathVariable Long id, RedirectAttributes ra) {
        catalogService.deleteStay(id);
        ra.addFlashAttribute("catalogMessage", "Stay removed.");
        return "redirect:/admin/catalog";
    }

    @PostMapping("/home-costs")
    public String saveHomeCost(
            @RequestParam Long treatmentId,
            @RequestParam Region region,
            @RequestParam int costUsd,
            RedirectAttributes ra) {
        catalogService.saveHomeCost(treatmentId, region, costUsd);
        ra.addFlashAttribute("catalogMessage", "Home-country comparison cost updated.");
        return "redirect:/admin/catalog";
    }
}
