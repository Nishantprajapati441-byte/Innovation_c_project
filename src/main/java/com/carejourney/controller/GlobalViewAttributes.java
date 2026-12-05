package com.carejourney.controller;

import com.carejourney.entity.Region;
import com.carejourney.entity.SiteSetting;
import com.carejourney.repository.SiteSettingRepository;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.Year;
import java.util.Locale;

/**
 * Exposes shared view attributes (language, RTL flag, active region, currency,
 * WhatsApp number, and current path) to every Thymeleaf template.
 */
@ControllerAdvice
public class GlobalViewAttributes {

    private final RegionService regionService;
    private final SiteSettingRepository siteSettingRepository;
    private final CurrencyService currencyService;

    @Value("${carejourney.whatsapp-number:+919800000000}")
    private String fallbackWhatsappNumber;

    public GlobalViewAttributes(
            RegionService regionService,
            SiteSettingRepository siteSettingRepository,
            CurrencyService currencyService) {
        this.regionService = regionService;
        this.siteSettingRepository = siteSettingRepository;
        this.currencyService = currencyService;
    }

    @ModelAttribute("currentLang")
    public String currentLang() {
        Locale locale = LocaleContextHolder.getLocale();
        return locale.getLanguage();
    }

    @ModelAttribute("isRtl")
    public boolean isRtl() {
        return "ar".equalsIgnoreCase(currentLang());
    }

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }

    @ModelAttribute("activeRegion")
    public Region activeRegion(HttpServletRequest request) {
        return regionService.resolveRegion(request);
    }

    @ModelAttribute("regionMeta")
    public RegionService.RegionMeta regionMeta(HttpServletRequest request) {
        return regionService.getMeta(regionService.resolveRegion(request));
    }

    @ModelAttribute("activeCurrency")
    public String activeCurrency(HttpServletRequest request) {
        Region region = regionService.resolveRegion(request);
        return regionService.resolveCurrency(request, region);
    }

    @ModelAttribute("availableCurrencies")
    public java.util.List<String> availableCurrencies(HttpServletRequest request) {
        Region region = regionService.resolveRegion(request);
        return regionService.getAvailableCurrencies(region);
    }

    @ModelAttribute("siteSetting")
    public SiteSetting siteSetting() {
        return siteSettingRepository.findById(1L).orElseGet(() -> {
            SiteSetting s = new SiteSetting();
            s.setWhatsappNumber(fallbackWhatsappNumber);
            return s;
        });
    }

    @ModelAttribute("whatsappDigits")
    public String whatsappDigits() {
        String num = siteSetting().getWhatsappNumber();
        return num.replaceAll("[^0-9]", "");
    }

    @ModelAttribute("currentYear")
    public int currentYear() {
        return Year.now().getValue();
    }

    @ModelAttribute("ratesUpdatedAt")
    public String ratesUpdatedAt() {
        return currencyService.getLastUpdatedDisplay();
    }

    @ModelAttribute("isAdminAuthenticated")
    public boolean isAdminAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null
                && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
