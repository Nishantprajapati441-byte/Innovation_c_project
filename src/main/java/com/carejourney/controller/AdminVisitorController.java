package com.carejourney.controller;

import com.carejourney.repository.VisitRepository;
import com.carejourney.service.AdminAnalyticsService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Displays aggregate visitor analytics by region, language, currency, and visited path.
 */
@Controller
@RequestMapping("/admin/visitors")
public class AdminVisitorController {

    private final AdminAnalyticsService analyticsService;
    private final VisitRepository visitRepository;

    public AdminVisitorController(AdminAnalyticsService analyticsService, VisitRepository visitRepository) {
        this.analyticsService = analyticsService;
        this.visitRepository = visitRepository;
    }

    @GetMapping
    public String visitors(Model model) {
        model.addAttribute("totalVisits", visitRepository.count());
        model.addAttribute("byRegion", analyticsService.getVisitorsByRegion());
        model.addAttribute("byLanguage", analyticsService.getVisitorsByLanguage());
        model.addAttribute("byCurrency", analyticsService.getVisitorsByCurrency());
        model.addAttribute("byPath", analyticsService.getVisitorsByPath());
        model.addAttribute("recentVisits",
                visitRepository.findAll(PageRequest.of(0, 25, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent());
        return "admin/visitors";
    }
}
