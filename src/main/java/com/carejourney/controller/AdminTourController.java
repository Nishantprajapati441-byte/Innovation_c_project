package com.carejourney.controller;

import com.carejourney.dto.CityTourForm;
import com.carejourney.entity.City;
import com.carejourney.entity.RecoveryLevel;
import com.carejourney.entity.TourType;
import com.carejourney.service.AdminCatalogService;
import com.carejourney.service.AdminTourService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Handles CRUD management, city/type filtering, and search for city sightseeing
 * tours under /admin/tours.
 */
@Controller
@RequestMapping("/admin/tours")
public class AdminTourController {

    private final AdminTourService tourService;
    private final AdminCatalogService catalogService;

    public AdminTourController(AdminTourService tourService, AdminCatalogService catalogService) {
        this.tourService = tourService;
        this.catalogService = catalogService;
    }

    @GetMapping
    public String listTours(
            @RequestParam(required = false) Long cityId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long editId,
            Model model) {

        if (!model.containsAttribute("tourForm")) {
            CityTourForm form = (editId != null)
                    ? tourService.loadFormForEdit(editId)
                    : new CityTourForm();
            model.addAttribute("tourForm", form);
        }

        populateListModel(model, cityId, type, q, editId != null);
        return "admin/tours";
    }

    @PostMapping("/save")
    public String saveTour(
            @Valid @ModelAttribute("tourForm") CityTourForm tourForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        String returnTo = safeReturnTo(tourForm.getReturnTo());
        if (bindingResult.hasErrors()) {
            if (returnTo != null && returnTo.startsWith("/admin/cities/")) {
                Long cityId = tourForm.getCityId();
                City city = catalogService.getCityById(cityId);
                model.addAttribute("city", city);
                model.addAttribute("hospitalCount", catalogService.countHospitalsInCity(cityId));
                model.addAttribute("tourCount", catalogService.countToursInCity(cityId));
                model.addAttribute("tours", tourService.findByCityId(cityId));
                model.addAttribute("tourTypes", TourType.values());
                model.addAttribute("recoveryLevels", RecoveryLevel.values());
                model.addAttribute("editingTour", tourForm.getId() != null);
                return "admin/city-detail";
            }
            populateListModel(model, null, null, "", tourForm.getId() != null);
            return "admin/tours";
        }

        tourService.saveTour(tourForm);
        redirectAttributes.addFlashAttribute("tourSuccess",
                tourForm.getId() != null ? "City tour updated." : "City tour created.");
        return "redirect:" + (returnTo != null ? returnTo : "/admin/tours");
    }

    @PostMapping("/{id}/delete")
    public String deleteTour(
            @PathVariable Long id,
            @RequestParam(required = false) String returnTo,
            RedirectAttributes redirectAttributes) {
        tourService.deleteTour(id);
        redirectAttributes.addFlashAttribute("tourSuccess", "City tour deleted.");
        String safe = safeReturnTo(returnTo);
        return "redirect:" + (safe != null ? safe : "/admin/tours");
    }

    private void populateListModel(Model model, Long cityId, String type, String q, boolean editing) {
        model.addAttribute("tours", tourService.findFiltered(cityId, type, q));
        model.addAttribute("cities", catalogService.allCities());
        model.addAttribute("tourTypes", TourType.values());
        model.addAttribute("recoveryLevels", RecoveryLevel.values());
        model.addAttribute("cityId", cityId);
        model.addAttribute("type", type != null ? type : "");
        model.addAttribute("q", q != null ? q : "");
        model.addAttribute("editing", editing);
    }

    private String safeReturnTo(String returnTo) {
        if (returnTo != null && returnTo.startsWith("/admin/")) {
            return returnTo;
        }
        return null;
    }
}
