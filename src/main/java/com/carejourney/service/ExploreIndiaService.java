package com.carejourney.service;

import com.carejourney.config.GeoapifyProperties;
import com.carejourney.dto.*;
import com.carejourney.entity.*;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.ExploreDestinationRepository;
import com.carejourney.repository.HospitalRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Core backend service for CareJourney Explore India:
 * - Resolves selected hospital city &amp; public coordinates
 * - Queries verified Indian destinations grouped by city &amp; category
 * - Calculates editable 8-category indicative tourism budgets across Budget/Standard/Premium tiers
 * - Enforces medical schedule awareness (never schedules sightseeing during treatment/admission)
 * - Fetches optional cached driving routes from Geoapify without transmitting PII
 */
@Service
public class ExploreIndiaService {

    private static final Logger log = LoggerFactory.getLogger(ExploreIndiaService.class);

    public static final String DAY_ARRIVAL = "ARRIVAL";
    public static final String DAY_MEDICAL = "MEDICAL_RESTRICTED";
    public static final String DAY_RECOVERY = "RECOVERY_REST";
    public static final String DAY_SIGHTSEEING = "OPTIONAL_SIGHTSEEING";
    public static final String DAY_DEPARTURE = "DEPARTURE";

    private static final Map<String, BigDecimal[]> CITY_GATEWAY_COORDS = Map.of(
            "delhi", new BigDecimal[]{new BigDecimal("28.6139000"), new BigDecimal("77.2090000")},
            "mumbai", new BigDecimal[]{new BigDecimal("19.0760000"), new BigDecimal("72.8777000")},
            "chennai", new BigDecimal[]{new BigDecimal("13.0827000"), new BigDecimal("80.2707000")},
            "bangalore", new BigDecimal[]{new BigDecimal("12.9716000"), new BigDecimal("77.5946000")},
            "lucknow", new BigDecimal[]{new BigDecimal("26.8467000"), new BigDecimal("80.9462000")},
            "varanasi", new BigDecimal[]{new BigDecimal("25.3176000"), new BigDecimal("82.9739000")},
            "hyderabad", new BigDecimal[]{new BigDecimal("17.3850000"), new BigDecimal("78.4867000")}
    );

    public record HospitalContext(
            String hospitalSlug,
            String hospitalName,
            String citySlug,
            String cityName,
            BigDecimal latitude,
            BigDecimal longitude,
            boolean usingHospitalCoordinates
    ) {}

    private final ExploreDestinationRepository destinationRepository;
    private final HospitalRepository hospitalRepository;
    private final CityRepository cityRepository;
    private final CurrencyService currencyService;
    private final GeoapifyClient geoapifyClient;
    private final GeoapifyProperties geoapifyProperties;
    private final LocationCacheService locationCacheService;
    private final CreditGuard creditGuard;
    private final ObjectMapper objectMapper;

    public ExploreIndiaService(
            ExploreDestinationRepository destinationRepository,
            HospitalRepository hospitalRepository,
            CityRepository cityRepository,
            CurrencyService currencyService,
            GeoapifyClient geoapifyClient,
            GeoapifyProperties geoapifyProperties,
            LocationCacheService locationCacheService,
            CreditGuard creditGuard,
            ObjectMapper objectMapper) {
        this.destinationRepository = destinationRepository;
        this.hospitalRepository = hospitalRepository;
        this.cityRepository = cityRepository;
        this.currencyService = currencyService;
        this.geoapifyClient = geoapifyClient;
        this.geoapifyProperties = geoapifyProperties;
        this.locationCacheService = locationCacheService;
        this.creditGuard = creditGuard;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public HospitalContext resolveHospitalContext(String hospitalSlug, String requestedCitySlug) {
        if (hospitalSlug != null && !hospitalSlug.isBlank()) {
            Optional<Hospital> opt = hospitalRepository.findBySlugAndStatus(hospitalSlug.trim(), HospitalStatus.PUBLISHED);
            if (opt.isPresent()) {
                Hospital h = opt.get();
                City city = h.getCity();
                String cSlug = city != null ? city.getSlug() : "delhi";
                String cName = city != null ? city.getName() : "Delhi";
                if (h.getLatitude() != null && h.getLongitude() != null) {
                    return new HospitalContext(h.getSlug(), h.getName(), cSlug, cName, h.getLatitude(), h.getLongitude(), true);
                }
                BigDecimal[] fallback = CITY_GATEWAY_COORDS.getOrDefault(cSlug.toLowerCase(Locale.ROOT), CITY_GATEWAY_COORDS.get("delhi"));
                return new HospitalContext(h.getSlug(), h.getName(), cSlug, cName, fallback[0], fallback[1], false);
            }
        }

        String normCity = (requestedCitySlug != null && !requestedCitySlug.isBlank())
                ? requestedCitySlug.trim().toLowerCase(Locale.ROOT)
                : "delhi";
        String cityName = cityRepository.findBySlug(normCity).map(City::getName).orElse(capitalize(normCity));
        BigDecimal[] fallback = CITY_GATEWAY_COORDS.getOrDefault(normCity, CITY_GATEWAY_COORDS.get("delhi"));
        return new HospitalContext(null, null, normCity, cityName, fallback[0], fallback[1], false);
    }

    @Transactional(readOnly = true)
    public List<ExploreDestinationDto> findDestinations(String citySlug, String categoryFilter, String lang) {
        String normCity = (citySlug != null && !citySlug.isBlank()) ? citySlug.trim().toLowerCase(Locale.ROOT) : "";
        String normCategory = (categoryFilter != null && !categoryFilter.isBlank()) ? categoryFilter.trim().toUpperCase(Locale.ROOT) : "";

        return destinationRepository.findByActiveTrueOrderByNearbyExcursionAscNameEnAsc().stream()
                .filter(d -> normCategory.isEmpty() || "ALL".equals(normCategory) || d.getCategory().name().equals(normCategory))
                .map(d -> {
                    boolean matches = d.matchesGateway(normCity);
                    return new ExploreDestinationDto(
                            d.getSlug(),
                            d.getCitySlug(),
                            d.getLocalizedCity(lang),
                            d.getLocalizedName(lang),
                            d.getCategory().name(),
                            d.getCategory().getLocalizedLabel(lang),
                            d.getLocalizedSummary(lang),
                            d.getLatitude(),
                            d.getLongitude(),
                            d.getImagePath(),
                            d.getRecoveryLevel().name(),
                            d.isNearbyExcursion(),
                            matches
                    );
                })
                .sorted(Comparator
                        .comparing(ExploreDestinationDto::matchesGateway).reversed()
                        .thenComparing(ExploreDestinationDto::nearbyExcursion)
                        .thenComparing(ExploreDestinationDto::name))
                .toList();
    }

    /**
     * Fetches a driving route between two public coordinates using Geoapify Routing API,
     * backed strictly by PlacesCache + CreditGuard and sending zero PII.
     */
    public ExploreRouteDto fetchRoute(
            BigDecimal fromLat,
            BigDecimal fromLon,
            BigDecimal toLat,
            BigDecimal toLon) {
        if (fromLat == null || fromLon == null || toLat == null || toLon == null) {
            return ExploreRouteDto.unavailable("Valid origin and destination coordinates are required.");
        }

        String cacheKey = LocationCacheService.buildRouteCacheKey(fromLat, fromLon, toLat, toLon);
        String querySummary = LocationCacheService.buildRouteQuerySummary(fromLat, fromLon, toLat, toLon);

        Optional<ExploreRouteDto> cached = locationCacheService.findValidRouteEntry(cacheKey);
        if (cached.isPresent()) {
            creditGuard.recordCacheHit();
            return cached.get();
        }

        if (!geoapifyProperties.isEnabled() || !geoapifyProperties.hasApiKey()) {
            return ExploreRouteDto.unavailable(
                    "Route distance and duration unavailable without an active Geoapify routing configuration.");
        }

        CreditGuard.ReservationDecision decision = creditGuard.tryReserveCredit(GeoapifyOperation.ROUTING);
        if (!decision.allowed()) {
            return ExploreRouteDto.unavailable(
                    "Daily Geoapify lookup budget reached; route distance is temporarily paused.");
        }

        GeoapifyClient.RouteClientResult clientResult;
        try {
            clientResult = geoapifyClient.fetchDriveRoute(fromLat, fromLon, toLat, toLon);
        } catch (RuntimeException ex) {
            creditGuard.recordExternalFailure(GeoapifyOperation.ROUTING);
            return ExploreRouteDto.unavailable("Unable to compute driving route right now.");
        }

        if (!clientResult.requestSucceeded()) {
            creditGuard.recordExternalFailure(GeoapifyOperation.ROUTING);
            return ExploreRouteDto.unavailable(
                    clientResult.errorMessage() != null ? clientResult.errorMessage() : "Route lookup failed.");
        }

        if (clientResult.routeFeature().isEmpty() || clientResult.routeFeature().get().properties() == null) {
            creditGuard.recordExternalFailure(GeoapifyOperation.ROUTING);
            return ExploreRouteDto.unavailable("No driving route returned for this coordinate pair.");
        }

        GeoapifyRouteResponse.Feature feature = clientResult.routeFeature().get();
        Double distMeters = feature.properties().distance();
        Double timeSec = feature.properties().time();
        if (distMeters == null || timeSec == null) {
            creditGuard.recordExternalFailure(GeoapifyOperation.ROUTING);
            return ExploreRouteDto.unavailable("Incomplete routing distance or duration returned.");
        }

        BigDecimal km = BigDecimal.valueOf(distMeters / 1000.0).setScale(1, RoundingMode.HALF_UP);
        int mins = (int) Math.max(1, Math.round(timeSec / 60.0));
        List<List<Double>> polyline = extractLatLonPolyline(feature.geometry());

        ExploreRouteDto dto = new ExploreRouteDto(
                true, false, km, mins, polyline,
                "Geoapify driving estimate (indicative; actual road times vary with traffic).");
        creditGuard.recordExternalSuccess(GeoapifyOperation.ROUTING);
        locationCacheService.saveRouteResult(cacheKey, querySummary, dto);
        return dto;
    }

    /**
     * Computes an indicative tourism budget completely separate from medical treatment charges,
     * across 8 user-editable categories plus side-by-side Budget / Standard / Premium comparison.
     */
    @Transactional(readOnly = true)
    public TravelBudgetResponse calculateBudget(TravelBudgetRequest request, String lang) {
        String normCurrency = CurrencyService.normalizeCurrency(
                request != null && request.currency() != null ? request.currency() : "USD");
        TravelTier budgetTier = TravelTier.fromName(request != null ? request.budgetTier() : null);
        TravelTier accomTier = TravelTier.fromName(
                request != null && request.accommodationTier() != null ? request.accommodationTier() : budgetTier.name());
        int travellers = Math.max(1, request != null && request.travellers() != null ? request.travellers() : 1);
        int companions = Math.max(0, request != null && request.companions() != null ? request.companions() : 0);
        int totalPersons = travellers + companions;
        int travelDays = Math.min(90, Math.max(1, request != null && request.travelDays() != null ? request.travelDays() : 7));

        List<String> destSlugs = (request != null && request.destinationSlugs() != null)
                ? request.destinationSlugs().stream().filter(s -> s != null && !s.isBlank()).distinct().toList()
                : List.of();
        int destCount = destSlugs.size();
        int nearbyCount = countNearbyExcursions(destSlugs);
        Map<String, TravelBudgetRequest.CategoryOverride> overrides =
                (request != null && request.overrides() != null) ? request.overrides() : Map.of();

        List<TravelBudgetResponse.CategoryLine> breakdown = computeBreakdown(
                budgetTier, accomTier, totalPersons, travelDays, destCount, nearbyCount, normCurrency, overrides, lang);

        long totalMinInr = breakdown.stream().mapToLong(TravelBudgetResponse.CategoryLine::minInr).sum();
        long totalMaxInr = breakdown.stream().mapToLong(TravelBudgetResponse.CategoryLine::maxInr).sum();
        long perPersonMinInr = Math.round((double) totalMinInr / totalPersons);
        long perPersonMaxInr = Math.round((double) totalMaxInr / totalPersons);
        long dailyMinInr = Math.round((double) totalMinInr / travelDays);
        long dailyMaxInr = Math.round((double) totalMaxInr / travelDays);

        List<TravelBudgetResponse.TierSummary> tiers = new ArrayList<>();
        for (TravelTier tier : TravelTier.values()) {
            List<TravelBudgetResponse.CategoryLine> tierLines = computeBreakdown(
                    tier, tier, totalPersons, travelDays, destCount, nearbyCount, normCurrency, Map.of(), lang);
            long tMin = tierLines.stream().mapToLong(TravelBudgetResponse.CategoryLine::minInr).sum();
            long tMax = tierLines.stream().mapToLong(TravelBudgetResponse.CategoryLine::maxInr).sum();
            tiers.add(new TravelBudgetResponse.TierSummary(
                    tier.name(),
                    tier.getLocalizedLabel(lang),
                    tMin,
                    tMax,
                    formatConvertedRange(tMin, tMax, normCurrency),
                    formatInrRange(tMin, tMax)
            ));
        }

        String sepNote = switch ((lang == null ? "en" : lang).toLowerCase(Locale.ROOT)) {
            case "fr" -> "Budget tourisme uniquement. Totalement séparé des frais hospitaliers et cliniques.";
            case "ar" -> "تقديرات السفر والسياحة فقط — منفصلة تماماً عن تكاليف المستشفى والعلاج الطبي.";
            default -> "Travel & tourism budget only. Completely separate from hospital and clinical treatment fees.";
        };
        String disclaimer = switch ((lang == null ? "en" : lang).toLowerCase(Locale.ROOT)) {
            case "fr" -> "Fourchettes indicatives modifiables selon vos hypothèses. Tarifs réels variables selon la saison et la disponibilité.";
            case "ar" -> "تقديرات استرشادية قابلة للتعديل وليست أسعار حجز مباشرة؛ قد تختلف التكلفة الفعلية حسب الموسم والتوافر.";
            default -> "Editable indicative planning estimates, not live ticket or booking quotes. Actual fares and hotel rates vary by season.";
        };

        return new TravelBudgetResponse(
                normCurrency,
                budgetTier.name(),
                accomTier.name(),
                totalPersons,
                travelDays,
                destCount,
                nearbyCount,
                totalMinInr,
                totalMaxInr,
                formatInrRange(totalMinInr, totalMaxInr),
                formatConvertedRange(totalMinInr, totalMaxInr, normCurrency),
                perPersonMinInr,
                perPersonMaxInr,
                formatConvertedRange(perPersonMinInr, perPersonMaxInr, normCurrency),
                dailyMinInr,
                dailyMaxInr,
                formatConvertedRange(dailyMinInr, dailyMaxInr, normCurrency),
                breakdown,
                tiers,
                currencyService.getLastUpdatedDisplay(),
                sepNote,
                disclaimer
        );
    }

    /**
     * Builds or validates a day-wise itinerary ensuring sightseeing is optional and never
     * placed inside expected medical treatment / hospital admission dates.
     */
    public ScheduleValidationResult validateAndNormalizeItinerary(
            LocalDate treatmentStart,
            LocalDate treatmentEnd,
            LocalDate sightseeingStart,
            LocalDate sightseeingEnd,
            List<ItineraryDayDto> proposedDays) {

        boolean provisional = (treatmentStart == null || treatmentEnd == null);
        List<String> warnings = new ArrayList<>();
        if (provisional) {
            warnings.add("Medical dates are not confirmed yet; this travel plan is marked provisional.");
        }
        if (treatmentStart != null && treatmentEnd != null && treatmentEnd.isBefore(treatmentStart)) {
            warnings.add("Expected treatment end date cannot be earlier than treatment start date.");
        }

        List<ItineraryDayDto> normalized = new ArrayList<>();
        boolean hasConflicts = false;

        if (proposedDays != null) {
            int dayIdx = 1;
            for (ItineraryDayDto d : proposedDays) {
                boolean insideTreatment = isWithinTreatmentWindow(d.date(), treatmentStart, treatmentEnd);
                boolean hasSightseeing = DAY_SIGHTSEEING.equalsIgnoreCase(d.dayType())
                        || (d.destinationSlugs() != null && !d.destinationSlugs().isEmpty());

                if (insideTreatment && hasSightseeing) {
                    hasConflicts = true;
                    warnings.add("Day " + d.dayNumber() + " falls during medical admission/restricted dates; sightseeing removed. Follow your treating doctor's advice.");
                    normalized.add(new ItineraryDayDto(
                            dayIdx++,
                            d.date(),
                            DAY_MEDICAL,
                            d.title() != null && !d.title().isBlank() ? d.title() : "Medical consultation / hospital stay",
                            List.of(),
                            d.accommodationNote(),
                            d.approximateDuration(),
                            0L,
                            0L,
                            "Sightseeing paused during medical treatment window. Follow treating doctor's advice.",
                            true
                    ));
                } else {
                    normalized.add(new ItineraryDayDto(
                            dayIdx++,
                            d.date(),
                            d.dayType() != null && !d.dayType().isBlank() ? d.dayType() : DAY_RECOVERY,
                            d.title(),
                            d.destinationSlugs() != null ? d.destinationSlugs() : List.of(),
                            d.accommodationNote(),
                            d.approximateDuration(),
                            d.dailySpendMinInr(),
                            d.dailySpendMaxInr(),
                            d.notes(),
                            insideTreatment || DAY_MEDICAL.equalsIgnoreCase(d.dayType())
                    ));
                }
            }
        }

        if (sightseeingStart != null && isWithinTreatmentWindow(sightseeingStart, treatmentStart, treatmentEnd)) {
            hasConflicts = true;
            warnings.add("Requested sightseeing start date overlaps with treatment dates.");
        }

        return new ScheduleValidationResult(provisional, hasConflicts, warnings, normalized);
    }

    public List<ItineraryDayDto> parseItineraryJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<String> parseStringListJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<TravelBudgetResponse.CategoryLine> parseBreakdownJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private int countNearbyExcursions(List<String> slugs) {
        if (slugs == null || slugs.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String slug : slugs) {
            if (destinationRepository.findBySlugAndActiveTrue(slug).map(ExploreDestination::isNearbyExcursion).orElse(false)) {
                count++;
            }
        }
        return count;
    }

    private List<TravelBudgetResponse.CategoryLine> computeBreakdown(
            TravelTier budgetTier,
            TravelTier accomTier,
            int persons,
            int days,
            int destCount,
            int nearbyCount,
            String currency,
            Map<String, TravelBudgetRequest.CategoryOverride> overrides,
            String lang) {

        int rooms = Math.max(1, (persons + 1) / 2);

        long[] accPerNight = switch (accomTier) {
            case BUDGET -> new long[]{1800, 3200};
            case STANDARD -> new long[]{3800, 6500};
            case PREMIUM -> new long[]{8500, 15000};
        };
        long[] localPerDay = switch (budgetTier) {
            case BUDGET -> new long[]{600, 1100};
            case STANDARD -> new long[]{1400, 2400};
            case PREMIUM -> new long[]{3000, 5000};
        };
        long[] intercityPerTrip = switch (budgetTier) {
            case BUDGET -> new long[]{2500, 4500};
            case STANDARD -> new long[]{5500, 9500};
            case PREMIUM -> new long[]{11000, 18000};
        };
        long[] mealsPerPersonDay = switch (budgetTier) {
            case BUDGET -> new long[]{700, 1200};
            case STANDARD -> new long[]{1400, 2400};
            case PREMIUM -> new long[]{3000, 5200};
        };
        long[] activityPerDest = switch (budgetTier) {
            case BUDGET -> new long[]{400, 800};
            case STANDARD -> new long[]{1000, 2000};
            case PREMIUM -> new long[]{2500, 4500};
        };
        long[] miscPerPersonDay = switch (budgetTier) {
            case BUDGET -> new long[]{300, 600};
            case STANDARD -> new long[]{600, 1000};
            case PREMIUM -> new long[]{1200, 2000};
        };

        List<TravelBudgetResponse.CategoryLine> lines = new ArrayList<>();
        long subtotalMin = 0;
        long subtotalMax = 0;

        subtotalMin += addCategoryLine(lines, "accommodation", label("Accommodation", "Hébergement", "الإقامة الفندقية", lang),
                accPerNight[0] * rooms * days, accPerNight[1] * rooms * days,
                rooms + " room(s) × " + days + " nights (indicative)", currency, overrides);

        subtotalMin += addCategoryLine(lines, "localTransport", label("Local Transportation", "Transport local", "المواصلات المحلية", lang),
                localPerDay[0] * days, localPerDay[1] * days,
                days + " day(s) city cabs / accessible transfers (indicative)", currency, overrides);

        subtotalMin += addCategoryLine(lines, "intercityTransport", label("Intercity Transportation", "Transport interurbain", "التنقل بين المدن", lang),
                intercityPerTrip[0] * nearbyCount, intercityPerTrip[1] * nearbyCount,
                nearbyCount > 0 ? nearbyCount + " nearby excursion transfer(s) (indicative)" : "No intercity excursions selected", currency, overrides);

        subtotalMin += addCategoryLine(lines, "meals", label("Food & Meals", "Repas & alimentation", "الطعام والوجبات", lang),
                mealsPerPersonDay[0] * persons * days, mealsPerPersonDay[1] * persons * days,
                persons + " person(s) × " + days + " days (indicative)", currency, overrides);

        subtotalMin += addCategoryLine(lines, "entryTickets", label("Attraction Entry Estimates", "Billets d'entrée (estimatifs)", "تذاكر المعالم (استرشادية)", lang),
                300L * persons * destCount, 1200L * persons * destCount,
                destCount > 0 ? destCount + " destination(s) indicative allowance" : "No attractions selected", currency, overrides);

        subtotalMin += addCategoryLine(lines, "activities", label("Sightseeing Activities & Guides", "Visites & activités", "الأنشطة والجولات", lang),
                activityPerDest[0] * destCount, activityPerDest[1] * destCount,
                destCount > 0 ? "Optional guided local visits (indicative)" : "No activities selected", currency, overrides);

        subtotalMin += addCategoryLine(lines, "misc", label("Additional Expenses", "Dépenses complémentaires", "مصاريف إضافية", lang),
                miscPerPersonDay[0] * persons * days, miscPerPersonDay[1] * persons * days,
                "SIM, local assistance & incidentals (indicative)", currency, overrides);

        for (TravelBudgetResponse.CategoryLine l : lines) {
            subtotalMax += l.maxInr();
        }
        long contMin = Math.round(subtotalMin * 0.10);
        long contMax = Math.round(subtotalMax * 0.10);
        addCategoryLine(lines, "contingency", label("Optional Contingency Allowance", "Marge d'imprévus optionnelle", "احتياطي الطوارئ الاختياري", lang),
                contMin, contMax, "Suggested 10% travel buffer (editable)", currency, overrides);

        return lines;
    }

    private long addCategoryLine(
            List<TravelBudgetResponse.CategoryLine> target,
            String key,
            String label,
            long defaultMin,
            long defaultMax,
            String assumptionNote,
            String currency,
            Map<String, TravelBudgetRequest.CategoryOverride> overrides) {

        TravelBudgetRequest.CategoryOverride ov = overrides.get(key);
        long min = (ov != null && ov.minInr() != null && ov.minInr() >= 0) ? ov.minInr() : defaultMin;
        long max = (ov != null && ov.maxInr() != null && ov.maxInr() >= min) ? ov.maxInr() : Math.max(min, defaultMax);

        int safeMin = (int) Math.min(Integer.MAX_VALUE, min);
        int safeMax = (int) Math.min(Integer.MAX_VALUE, max);
        long convMin = currencyService.convertInr(safeMin, currency);
        long convMax = currencyService.convertInr(safeMax, currency);

        target.add(new TravelBudgetResponse.CategoryLine(
                key,
                label,
                min,
                max,
                convMin,
                convMax,
                formatConvertedRange(min, max, currency),
                formatInrRange(min, max),
                assumptionNote
        ));
        return min;
    }

    private String formatConvertedRange(long minInr, long maxInr, String currency) {
        long cMin = currencyService.convertInr((int) Math.min(Integer.MAX_VALUE, minInr), currency);
        long cMax = currencyService.convertInr((int) Math.min(Integer.MAX_VALUE, maxInr), currency);
        if (cMin == cMax) {
            return currencyService.formatAmount(cMin, currency);
        }
        return currencyService.formatAmount(cMin, currency) + " – " + currencyService.formatAmount(cMax, currency);
    }

    private String formatInrRange(long minInr, long maxInr) {
        if (minInr == maxInr) {
            return currencyService.formatInr(minInr);
        }
        return currencyService.formatInr(minInr) + " – " + currencyService.formatInr(maxInr);
    }

    private static boolean isWithinTreatmentWindow(LocalDate target, LocalDate start, LocalDate end) {
        if (target == null || start == null || end == null) {
            return false;
        }
        return !target.isBefore(start) && !target.isAfter(end);
    }

    private static List<List<Double>> extractLatLonPolyline(GeoapifyRouteResponse.Geometry geometry) {
        if (geometry == null || geometry.coordinates() == null) {
            return List.of();
        }
        List<List<Double>> out = new ArrayList<>();
        if (geometry.coordinates() instanceof List<?> outer && !outer.isEmpty()) {
            Object first = outer.get(0);
            if (first instanceof List<?> inner && !inner.isEmpty() && inner.get(0) instanceof List<?>) {
                for (Object segmentObj : outer) {
                    if (segmentObj instanceof List<?> segment) {
                        appendPoints(segment, out);
                    }
                }
            } else {
                appendPoints(outer, out);
            }
        }
        return out;
    }

    private static void appendPoints(List<?> rawPoints, List<List<Double>> target) {
        for (Object ptObj : rawPoints) {
            if (ptObj instanceof List<?> pair && pair.size() >= 2
                    && pair.get(0) instanceof Number lon && pair.get(1) instanceof Number lat) {
                target.add(List.of(lat.doubleValue(), lon.doubleValue()));
            }
        }
    }

    private static String label(String en, String fr, String ar, String lang) {
        if ("fr".equalsIgnoreCase(lang)) return fr;
        if ("ar".equalsIgnoreCase(lang)) return ar;
        return en;
    }

    private static String capitalize(String raw) {
        if (raw == null || raw.isBlank()) return "";
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }
}
