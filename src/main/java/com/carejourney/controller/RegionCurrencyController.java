package com.carejourney.controller;

import com.carejourney.entity.Region;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.RegionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.LocaleResolver;

import java.util.Locale;

/**
 * Handles visitor region and currency overrides, persisting choices in cookies
 * and automatically switching language + default currency when region changes.
 */
@Controller
@RequestMapping("/preferences")
public class RegionCurrencyController {

    private final RegionService regionService;
    private final LocaleResolver localeResolver;

    public RegionCurrencyController(RegionService regionService, LocaleResolver localeResolver) {
        this.regionService = regionService;
        this.localeResolver = localeResolver;
    }

    @GetMapping("/region")
    public String setRegion(
            @RequestParam String region,
            @RequestParam(required = false, defaultValue = "/") String redirect,
            HttpServletRequest request,
            HttpServletResponse response) {

        Region resolved = Region.fromCode(region);
        RegionService.RegionMeta meta = regionService.getMeta(resolved);

        regionService.saveCookie(response, RegionService.REGION_COOKIE, resolved.getCode());
        regionService.saveCookie(response, RegionService.CURRENCY_COOKIE, meta.defaultCurrency());
        localeResolver.setLocale(request, response, Locale.forLanguageTag(meta.defaultLang()));

        return "redirect:" + sanitizeRedirect(redirect);
    }

    @GetMapping("/currency")
    public String setCurrency(
            @RequestParam String currency,
            @RequestParam(required = false, defaultValue = "/") String redirect,
            HttpServletResponse response) {

        String normalized = CurrencyService.normalizeCurrency(currency);
        regionService.saveCookie(response, RegionService.CURRENCY_COOKIE, normalized);
        return "redirect:" + sanitizeRedirect(redirect);
    }

    private String sanitizeRedirect(String target) {
        if (target == null || target.isBlank() || !target.startsWith("/") || target.startsWith("//")) {
            return "/";
        }
        return target;
    }
}
