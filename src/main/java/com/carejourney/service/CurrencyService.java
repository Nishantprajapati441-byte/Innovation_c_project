package com.carejourney.service;

import com.carejourney.entity.ExchangeRate;
import com.carejourney.repository.ExchangeRateRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Converts INR prices and USD home-country averages into the visitor's selected currency
 * using rates cached in the exchange_rate table (with static fallback for core currencies
 * and strict provider-availability checks for expanded regional currencies).
 */
@Service
public class CurrencyService {

    private static final Map<String, BigDecimal> CORE_STATIC_RATES_PER_INR = Map.of(
            "INR", BigDecimal.ONE,
            "USD", new BigDecimal("0.01190000"),
            "EUR", new BigDecimal("0.01100000"),
            "GBP", new BigDecimal("0.00940000"),
            "AED", new BigDecimal("0.04370000"),
            "SAR", new BigDecimal("0.04460000"),
            "NGN", new BigDecimal("19.20000000"),
            "KES", new BigDecimal("1.54000000"),
            "ZAR", new BigDecimal("0.21500000")
    );

    public static final Set<String> TRACKED_CURRENCIES = Set.of(
            "INR", "USD", "EUR", "GBP", "AED", "SAR", "NGN", "KES", "ZAR",
            "NPR", "BTN", "BDT", "LKR", "MVR", "PKR", "AFN", "MMK", "CNY"
    );

    private static final Set<String> SOUTH_ASIA_CURRENCIES = Set.of(
            "NPR", "BTN", "BDT", "LKR", "MVR", "PKR", "AFN", "MMK", "CNY"
    );

    private final ExchangeRateRepository exchangeRateRepository;

    public CurrencyService(ExchangeRateRepository exchangeRateRepository) {
        this.exchangeRateRepository = exchangeRateRepository;
    }

    public boolean isCurrencyAvailable(String currency) {
        if (currency == null || currency.isBlank()) {
            return false;
        }
        String code = currency.trim().toUpperCase(Locale.ROOT);
        if ("USD".equals(code) || "INR".equals(code)) {
            return true;
        }
        var opt = exchangeRateRepository.findById(code);
        if (opt.isPresent()) {
            ExchangeRate er = opt.get();
            return er.isProviderAvailable()
                    && er.getRatePerInr() != null
                    && er.getRatePerInr().compareTo(BigDecimal.ZERO) > 0;
        }
        // Only core seeded currencies have a static fallback; South Asian currencies require a live rate
        return CORE_STATIC_RATES_PER_INR.containsKey(code);
    }

    public List<String> filterAvailableCurrencies(List<String> candidates) {
        if (candidates == null) {
            return List.of("USD");
        }
        List<String> out = candidates.stream()
                .filter(this::isCurrencyAvailable)
                .toList();
        return out.isEmpty() ? List.of("USD") : out;
    }

    public BigDecimal getRatePerInr(String currency) {
        String code = normalizeCurrency(currency);
        return exchangeRateRepository.findById(code)
                .filter(er -> er.isProviderAvailable() && er.getRatePerInr() != null && er.getRatePerInr().compareTo(BigDecimal.ZERO) > 0)
                .map(ExchangeRate::getRatePerInr)
                .orElseGet(() -> CORE_STATIC_RATES_PER_INR.getOrDefault(code, CORE_STATIC_RATES_PER_INR.get("USD")));
    }

    public long convertInr(int amountInr, String targetCurrency) {
        BigDecimal rate = getRatePerInr(targetCurrency);
        return BigDecimal.valueOf(amountInr)
                .multiply(rate)
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
    }

    public long convertUsdToTarget(int amountUsd, String targetCurrency) {
        String code = normalizeCurrency(targetCurrency);
        if ("USD".equals(code)) {
            return amountUsd;
        }
        BigDecimal usdPerInr = getRatePerInr("USD");
        BigDecimal targetPerInr = getRatePerInr(code);
        if (usdPerInr.compareTo(BigDecimal.ZERO) <= 0) {
            return amountUsd;
        }
        return BigDecimal.valueOf(amountUsd)
                .divide(usdPerInr, 6, RoundingMode.HALF_UP)
                .multiply(targetPerInr)
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
    }

    public long convertUsdToInr(int amountUsd) {
        BigDecimal usdPerInr = getRatePerInr("USD");
        if (usdPerInr.compareTo(BigDecimal.ZERO) <= 0) {
            return amountUsd * 84L;
        }
        return BigDecimal.valueOf(amountUsd)
                .divide(usdPerInr, 0, RoundingMode.HALF_UP)
                .longValue();
    }

    public String formatAmount(long amount, String currency) {
        String code = normalizeCurrency(currency);
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);
        return code + " " + nf.format(amount);
    }

    public String formatInr(long amountInr) {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);
        return "INR " + nf.format(amountInr);
    }

    public static Map<String, BigDecimal> getStaticFallbackRates() {
        return CORE_STATIC_RATES_PER_INR;
    }

    public static Set<String> getTrackedCurrencies() {
        return TRACKED_CURRENCIES;
    }

    public static boolean isSouthAsiaCurrency(String code) {
        return code != null && SOUTH_ASIA_CURRENCIES.contains(code.trim().toUpperCase(Locale.ROOT));
    }

    public String getLastUpdatedDisplay() {
        return exchangeRateRepository.findAll().stream()
                .filter(ExchangeRate::isProviderAvailable)
                .map(ExchangeRate::getUpdatedAt)
                .filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder())
                .map(dt -> dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
                .orElse(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
    }

    public static String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return "USD";
        }
        String code = currency.trim().toUpperCase(Locale.ROOT);
        return TRACKED_CURRENCIES.contains(code) ? code : "USD";
    }
}
