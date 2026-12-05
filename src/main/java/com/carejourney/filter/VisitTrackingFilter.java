package com.carejourney.filter;

import com.carejourney.entity.Region;
import com.carejourney.entity.Visit;
import com.carejourney.repository.VisitRepository;
import com.carejourney.service.RegionService;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Set;

/**
 * Custom Jakarta Servlet Filter that records anonymous public page visits
 * (region, language, currency, path, timestamp) without storing raw IP addresses.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class VisitTrackingFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(VisitTrackingFilter.class);

    private static final Set<String> IGNORED_PREFIXES = Set.of(
            "/admin", "/api", "/css", "/js", "/images", "/uploads", "/preferences", "/error", "/health"
    );

    private final VisitRepository visitRepository;
    private final RegionService regionService;

    public VisitTrackingFilter(VisitRepository visitRepository, RegionService regionService) {
        this.visitRepository = visitRepository;
        this.regionService = regionService;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        chain.doFilter(request, response);

        if (!(request instanceof HttpServletRequest httpReq)) {
            return;
        }
        if (response instanceof HttpServletResponse httpResp && httpResp.getStatus() >= 400) {
            return;
        }
        if (!"GET".equalsIgnoreCase(httpReq.getMethod())) {
            return;
        }

        String path = httpReq.getRequestURI();
        if (shouldIgnore(path)) {
            return;
        }

        try {
            Region region = regionService.resolveRegion(httpReq);
            String currency = regionService.resolveCurrency(httpReq, region);
            String language = LocaleContextHolder.getLocale().getLanguage();
            if (language == null || language.isBlank()) {
                language = "en";
            }

            Visit visit = new Visit();
            visit.setRegion(region.getCode());
            visit.setLanguage(language);
            visit.setCurrency(currency);
            visit.setPath(path.length() > 255 ? path.substring(0, 255) : path);
            visitRepository.save(visit);
        } catch (Exception ex) {
            log.warn("Visit tracking skipped due to persistence error: {}", ex.getMessage());
        }
    }

    private boolean shouldIgnore(String path) {
        if (path == null || path.equals("/favicon.ico") || path.equals("/robots.txt")) {
            return true;
        }
        for (String prefix : IGNORED_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
