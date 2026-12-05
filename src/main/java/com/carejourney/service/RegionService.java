package com.carejourney.service;

import com.carejourney.entity.Region;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Manages visitor region selection (Africa, Middle East, USA/UK, India's neighbours, Other),
 * cookie persistence, available currencies, default language, and highlighted facilities.
 */
@Service
public class RegionService {

    public static final String REGION_COOKIE = "cj_region";
    public static final String CURRENCY_COOKIE = "cj_currency";

    private final CurrencyService currencyService;

    public RegionService(CurrencyService currencyService) {
        this.currencyService = currencyService;
    }

    public record RegionMeta(
            Region region,
            String defaultLang,
            String defaultCurrency,
            List<String> currencies,
            Set<String> highlightFacilities
    ) {}

    public RegionMeta getMeta(Region region) {
        return switch (region) {
            case AFRICA -> new RegionMeta(
                    Region.AFRICA,
                    "en",
                    "USD",
                    List.of("NGN", "KES", "ZAR", "USD"),
                    Set.of("halal_food", "prayer_room", "interpreters", "female_doctors")
            );
            case MIDDLE_EAST -> new RegionMeta(
                    Region.MIDDLE_EAST,
                    "ar",
                    "AED",
                    List.of("AED", "SAR", "USD"),
                    Set.of("halal_food", "prayer_room", "interpreters", "female_doctors")
            );
            case WEST -> new RegionMeta(
                    Region.WEST,
                    "en",
                    "USD",
                    List.of("USD", "EUR", "GBP"),
                    Set.of("airport_pickup", "wheelchair_access", "interpreters")
            );
            case SOUTH_ASIA -> new RegionMeta(
                    Region.SOUTH_ASIA,
                    "en",
                    currencyService.isCurrencyAvailable("NPR") ? "NPR" : "USD",
                    List.of("NPR", "BTN", "BDT", "LKR", "MVR", "PKR", "AFN", "MMK", "CNY", "USD"),
                    Set.of("interpreters", "vegetarian_menu", "halal_food", "airport_pickup")
            );
            case OTHER -> new RegionMeta(
                    Region.OTHER,
                    "en",
                    "USD",
                    List.of("USD", "EUR", "GBP"),
                    Set.of("airport_pickup", "wheelchair_access", "interpreters")
            );
        };
    }

    public List<String> getAvailableCurrencies(Region region) {
        return currencyService.filterAvailableCurrencies(getMeta(region).currencies());
    }

    /**
     * Resolves region from cookie first, otherwise guesses from Accept-Language header.
     */
    public Region resolveRegion(HttpServletRequest request) {
        String cookieVal = readCookie(request, REGION_COOKIE);
        if (cookieVal != null && !cookieVal.isBlank()) {
            return Region.fromCode(cookieVal);
        }
        Locale locale = request.getLocale();
        if (locale != null) {
            String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
            String country = locale.getCountry().toUpperCase(Locale.ROOT);
            if ("ar".equals(lang) || Set.of("AE", "SA", "QA", "KW", "OM", "BH", "EG", "JO").contains(country)) {
                return Region.MIDDLE_EAST;
            }
            if (Set.of("NP", "BT", "BD", "LK", "MV", "PK", "AF", "MM", "CN").contains(country)) {
                return Region.SOUTH_ASIA;
            }
            if ("fr".equals(lang) || Set.of("NG", "KE", "ZA", "GH", "ET", "TZ", "SN", "CM", "MA").contains(country)) {
                return Region.AFRICA;
            }
        }
        return Region.WEST;
    }

    public String resolveCurrency(HttpServletRequest request, Region region) {
        RegionMeta meta = getMeta(region);
        List<String> available = getAvailableCurrencies(region);
        String cookieCurrency = readCookie(request, CURRENCY_COOKIE);
        if (cookieCurrency != null) {
            String upper = cookieCurrency.toUpperCase(Locale.ROOT);
            if (available.contains(upper)) {
                return upper;
            }
        }
        return available.contains(meta.defaultCurrency()) ? meta.defaultCurrency() : "USD";
    }

    public void saveCookie(HttpServletResponse response, String name, String value) {
        Cookie cookie = new Cookie(name, value);
        cookie.setPath("/");
        cookie.setMaxAge(30 * 24 * 60 * 60);
        cookie.setHttpOnly(true);
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }

    private String readCookie(HttpServletRequest request, String name) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        for (Cookie c : request.getCookies()) {
            if (name.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}
