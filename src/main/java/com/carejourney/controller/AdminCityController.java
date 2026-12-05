package com.carejourney.controller;

import com.carejourney.dto.CityTourForm;
import com.carejourney.entity.City;
import com.carejourney.entity.RecoveryLevel;
import com.carejourney.entity.TourType;
import com.carejourney.service.AdminCatalogService;
import com.carejourney.service.AdminTourService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Serves per-city admin management pages (/admin/cities/{id}) including
 * city-scoped tour CRUD and protected city deletion checks.
 */
@Controller
@RequestMapping("/admin/cities")
public class AdminCityController {

    private final AdminCatalogService catalogService;
    private final AdminTourService tourService;

    public AdminCityController(AdminCatalogService catalogService, AdminTourService tourService) {
        this.catalogService = catalogService;
        this.tourService = tourService;
    }

    @GetMapping("/{id}")
    public String cityDetail(
            @PathVariable Long id,
            @RequestParam(required = false) Long editTourId,
            Model model) {
        City city = catalogService.getCityById(id);
        if (!model.containsAttribute("tourForm")) {
            CityTourForm form = (editTourId != null)
                    ? tourService.loadFormForEdit(editTourId)
                    : new CityTourForm();
            form.setCityId(city.getId());
            form.setReturnTo("/admin/cities/" + city.getId());
            model.addAttribute("tourForm", form);
        }
        model.addAttribute("city", city);
        model.addAttribute("hospitalCount", catalogService.countHospitalsInCity(id));
        model.addAttribute("tourCount", catalogService.countToursInCity(id));
        model.addAttribute("tours", tourService.findByCityId(id));
        model.addAttribute("tourTypes", TourType.values());
        model.addAttribute("recoveryLevels", RecoveryLevel.values());
        model.addAttribute("editingTour", editTourId != null);
        return "admin/city-detail";
    }

    @PostMapping("/{id}/toggle")
    public String toggleCity(
            @PathVariable Long id,
            @RequestParam(required = false) String returnTo,
            RedirectAttributes ra) {
        catalogService.toggleCityActive(id);
        ra.addFlashAttribute("cityMessage", "City status updated.");
        String safe = (returnTo != null && returnTo.startsWith("/admin/")) ? returnTo : "/admin/cities/" + id;
        return "redirect:" + safe;
    }

    @PostMapping("/{id}/delete")
    public String deleteCity(
            @PathVariable Long id,
            @RequestParam(required = false) String returnTo,
            RedirectAttributes ra) {
        String safe = (returnTo != null && returnTo.startsWith("/admin/")) ? returnTo : "/admin/cities/" + id;
        try {
            catalogService.deleteCity(id);
            ra.addFlashAttribute("catalogMessage", "City deleted.");
            return "redirect:/admin/catalog";
        } catch (IllegalStateException ex) {
            ra.addFlashAttribute("cityError", ex.getMessage());
            ra.addFlashAttribute("blockedCityId", id);
            return "redirect:" + safe;
        }
    }
}
