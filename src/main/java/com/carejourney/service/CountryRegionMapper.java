package com.carejourney.service;

import com.carejourney.entity.Region;
import com.carejourney.entity.SupportedCountry;
import com.carejourney.repository.SupportedCountryRepository;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Maps ISO 3166 2-letter country codes to CareJourney regions (including India's neighbours SOUTH_ASIA),
 * reads admin-configurable SupportedCountry overrides, suggests country currencies,
 * and builds localized, alphabetically sorted country lists from Java's Locale.getISOCountries().
 */
@Component
public class CountryRegionMapper {

    private static final Set<String> SOUTH_ASIA_CODES = Set.of(
            "NP", "BT", "BD", "LK", "MV", "PK", "AF", "MM", "CN"
    );

    private static final Map<String, String> COUNTRY_CURRENCIES = Map.of(
            "NP", "NPR",
            "BT", "BTN",
            "BD", "BDT",
            "LK", "LKR",
            "MV", "MVR",
            "PK", "PKR",
            "AF", "AFN",
            "MM", "MMK",
            "CN", "CNY"
    );

    private static final Set<String> AFRICA_CODES = Set.of(
            "DZ", "AO", "BJ", "BW", "BF", "BI", "CV", "CM", "CF", "TD", "KM", "CG", "CD",
            "CI", "DJ", "GQ", "ER", "SZ", "ET", "GA", "GM", "GH", "GN", "GW", "KE", "LS",
            "LR", "LY", "MG", "MW", "ML", "MR", "MU", "YT", "MA", "MZ", "NA", "NE", "NG",
            "RE", "RW", "SH", "ST", "SN", "SC", "SL", "SO", "ZA", "SS", "SD", "TZ", "TG",
            "TN", "UG", "EH", "ZM", "ZW"
    );

    private static final Set<String> MIDDLE_EAST_CODES = Set.of(
            "AE", "SA", "QA", "KW", "BH", "OM", "IQ", "JO", "LB", "YE", "IR", "IL", "SY",
            "TR", "EG", "PS"
    );

    private static final Set<String> WEST_CODES = Set.of(
            "US", "GB", "CA", "AU", "IE", "NZ"
    );

    public record CountryOption(String code, String name, String suggestedRegionCode, String suggestedCurrency) {}

    private final SupportedCountryRepository supportedCountryRepository;
    private final CurrencyService currencyService;

    public CountryRegionMapper(
            SupportedCountryRepository supportedCountryRepository,
            CurrencyService currencyService) {
        this.supportedCountryRepository = supportedCountryRepository;
        this.currencyService = currencyService;
    }

    public Region suggestDefaultRegion(String isoCountryCode) {
        if (isoCountryCode == null || isoCountryCode.isBlank()) {
            return Region.OTHER;
        }
        String code = isoCountryCode.trim().toUpperCase(Locale.ROOT);
        if (SOUTH_ASIA_CODES.contains(code)) {
            return Region.SOUTH_ASIA;
        }
        if (MIDDLE_EAST_CODES.contains(code)) {
            return Region.MIDDLE_EAST;
        }
        if (AFRICA_CODES.contains(code)) {
            return Region.AFRICA;
        }
        if (WEST_CODES.contains(code)) {
            return Region.WEST;
        }
        return Region.OTHER;
    }

    public Region suggestRegion(String isoCountryCode) {
        if (isoCountryCode == null || isoCountryCode.isBlank()) {
            return Region.OTHER;
        }
        String code = isoCountryCode.trim().toUpperCase(Locale.ROOT);
        return supportedCountryRepository.findById(code)
                .map(SupportedCountry::getRegion)
                .orElseGet(() -> suggestDefaultRegion(code));
    }

    public String suggestCurrencyForCountry(String isoCountryCode) {
        if (isoCountryCode == null || isoCountryCode.isBlank()) {
            return "USD";
        }
        String code = isoCountryCode.trim().toUpperCase(Locale.ROOT);
        String specific = COUNTRY_CURRENCIES.get(code);
        if (specific != null) {
            return currencyService.isCurrencyAvailable(specific) ? specific : "USD";
        }
        Region region = suggestRegion(code);
        return switch (region) {
            case MIDDLE_EAST -> "AED";
            case SOUTH_ASIA -> currencyService.isCurrencyAvailable("NPR") ? "NPR" : "USD";
            default -> "USD";
        };
    }

    public String getDisplayCountry(String isoCountryCode, Locale displayLocale) {
        if (isoCountryCode == null || isoCountryCode.isBlank()) {
            return "";
        }
        Locale target = new Locale.Builder().setRegion(isoCountryCode.trim().toUpperCase(Locale.ROOT)).build();
        return target.getDisplayCountry(displayLocale != null ? displayLocale : Locale.ENGLISH);
    }

    /**
     * Returns all enabled ISO 3166 countries sorted alphabetically in the active language,
     * applying admin-configured regions and enabled flags from supported_countries.
     */
    public List<CountryOption> getAllCountries(Locale displayLocale) {
        Locale effectiveLocale = displayLocale != null ? displayLocale : Locale.ENGLISH;
        Map<String, SupportedCountry> overrides = new HashMap<>();
        supportedCountryRepository.findAll().forEach(sc -> overrides.put(sc.getCode().toUpperCase(Locale.ROOT), sc));

        String[] isoCodes = Locale.getISOCountries();
        List<CountryOption> options = new ArrayList<>(isoCodes.length);

        for (String iso : isoCodes) {
            SupportedCountry sc = overrides.get(iso);
            if (sc != null && !sc.isEnabled()) {
                continue;
            }
            Locale countryLocale = new Locale.Builder().setRegion(iso).build();
            String displayName = countryLocale.getDisplayCountry(effectiveLocale);
            if (displayName == null || displayName.isBlank()) {
                displayName = iso;
            }
            Region region = sc != null ? sc.getRegion() : suggestDefaultRegion(iso);
            String curr = suggestCurrencyForCountry(iso);
            options.add(new CountryOption(iso, displayName, region.getCode(), curr));
        }

        Collator collator = Collator.getInstance(effectiveLocale);
        collator.setStrength(Collator.PRIMARY);
        options.sort((a, b) -> collator.compare(a.name(), b.name()));
        return options;
    }

    /**
     * Returns enabled countries in India's neighbours (SOUTH_ASIA) for the top optgroup.
     */
    public List<CountryOption> getNeighbourCountries(Locale displayLocale) {
        return getAllCountries(displayLocale).stream()
                .filter(c -> Region.SOUTH_ASIA.getCode().equals(c.suggestedRegionCode())
                        || SOUTH_ASIA_CODES.contains(c.code()))
                .filter(c -> Region.SOUTH_ASIA.getCode().equals(c.suggestedRegionCode()))
                .toList();
    }
}
