package com.carejourney.controller;

import com.carejourney.entity.RequestStatus;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.service.AdminAnalyticsService;
import com.carejourney.service.AdminPatientService;
import com.carejourney.service.AdminSseService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * Serves the admin login page, main dashboard with Chart.js analytics,
 * the SSE live notification stream, and a 10-second polling fallback endpoint.
 */
@Controller
@RequestMapping("/admin")
public class AdminDashboardController {

    private final AdminAnalyticsService analyticsService;
    private final AdminPatientService patientService;
    private final AdminSseService sseService;
    private final PatientRequestRepository patientRequestRepository;

    public AdminDashboardController(
            AdminAnalyticsService analyticsService,
            AdminPatientService patientService,
            AdminSseService sseService,
            PatientRequestRepository patientRequestRepository) {
        this.analyticsService = analyticsService;
        this.patientService = patientService;
        this.sseService = sseService;
        this.patientRequestRepository = patientRequestRepository;
    }

    public record LatestRequestSummary(Long id, String name, String country, String treatmentName, String status) {}

    @GetMapping("/login")
    public String loginPage() {
        return "admin/login";
    }

    @GetMapping({"", "/", "/dashboard"})
    public String dashboard(Model model) {
        model.addAttribute("stats", analyticsService.getDashboardStats());
        model.addAttribute("visitorsByRegion", analyticsService.getVisitorsByRegion());
        model.addAttribute("requestsByTreatment", analyticsService.getRequestsByTreatment());
        model.addAttribute("requestsByCountry", analyticsService.getRequestsByCountry());
        model.addAttribute("requestsOverTime", analyticsService.getRequestsOverTime());
        model.addAttribute("samplePriceCount", analyticsService.countSamplePrices());
        model.addAttribute("sampleHomeCostCount", analyticsService.countSampleHomeCosts());
        model.addAttribute("stalePrices", analyticsService.findStalePrices());
        model.addAttribute("latestRequests", patientService.findLatestTen());
        return "admin/dashboard";
    }

    @GetMapping(value = "/events/requests", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public SseEmitter streamPatientRequests() {
        return sseService.register();
    }

    @GetMapping("/api/latest-requests")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> latestRequestsPolling() {
        long newCount = patientRequestRepository.countByStatus(RequestStatus.NEW);
        List<LatestRequestSummary> latest = patientService.findLatestTen().stream()
                .map(r -> new LatestRequestSummary(
                        r.getId(),
                        r.getName(),
                        r.getCountry(),
                        r.getTreatment() != null ? r.getTreatment().getName() : "General",
                        r.getStatus().name()
                ))
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("newCount", newCount, "requests", latest));
    }
}
