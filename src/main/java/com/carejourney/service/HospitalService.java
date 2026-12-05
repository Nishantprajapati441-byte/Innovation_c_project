package com.carejourney.service;

import com.carejourney.dto.CostComparisonDto;
import com.carejourney.dto.HospitalFinderResponse;
import com.carejourney.dto.HospitalFinderResponse.*;
import com.carejourney.dto.HospitalOptionDto;
import com.carejourney.dto.HospitalPrice;
import com.carejourney.dto.TourismCityDto;
import com.carejourney.dto.TourismCityDto.StayItemDto;
import com.carejourney.dto.TourismCityDto.TourItemDto;
import com.carejourney.entity.*;
import com.carejourney.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Provides read queries for published hospitals, city-first filtering,
 * price-sorted comparison tables, cost-savings metrics, and city tourism add-ons.
 */
@Service
@Transactional(readOnly = true)
public class HospitalService {

    public static final String TRANSPLANT_LEGAL_NOTICE =
            "Transplants for foreign patients are subject to Indian law and require approval from the hospital's " +
            "authorization committee, donor documentation and eligibility checks. Availability and timelines vary. " +
            "Our team will confirm requirements before you travel.";

    public record PriceDisplay(
            Long convertedMin,
            String formattedConverted,
            String formattedInr,
            boolean priceOnRequest
    ) {}

    private final CityRepository cityRepository;
    private final HospitalRepository hospitalRepository;
    private final TreatmentRepository treatmentRepository;
    private final PriceProvider priceProvider;
    private final HomeCostRepository homeCostRepository;
    private final CityTourRepository cityTourRepository;
    private final StayRepository stayRepository;
    private final CurrencyService currencyService;
    private final RegionService regionService;

    public HospitalService(
            CityRepository cityRepository,
            HospitalRepository hospitalRepository,
            TreatmentRepository treatmentRepository,
            PriceProvider priceProvider,
            HomeCostRepository homeCostRepository,
            CityTourRepository cityTourRepository,
            StayRepository stayRepository,
            CurrencyService currencyService,
            RegionService regionService) {
        this.cityRepository = cityRepository;
        this.hospitalRepository = hospitalRepository;
        this.treatmentRepository = treatmentRepository;
        this.priceProvider = priceProvider;
        this.homeCostRepository = homeCostRepository;
        this.cityTourRepository = cityTourRepository;
        this.stayRepository = stayRepository;
        this.currencyService = currencyService;
        this.regionService = regionService;
    }

    public Integer findCheapestPublishedPriceInr(Long treatmentId) {
        if (treatmentId == null) {
            return null;
        }
        return priceProvider.fetchPrices().stream()
                .filter(p -> treatmentId.equals(p.treatmentId()))
                .filter(p -> !p.priceOnRequest() && p.priceInr() != null)
                .map(HospitalPrice::priceInr)
                .min(Integer::compareTo)
                .orElse(null);
    }

    public List<HospitalPrice> getPricesForHospital(Long hospitalId) {
        if (hospitalId == null) {
            return List.of();
        }
        return priceProvider.fetchPrices().stream()
                .filter(p -> hospitalId.equals(p.hospitalId()))
                .toList();
    }

    private Map<Long, List<HospitalPrice>> fetchPricesByHospital() {
        return priceProvider.fetchPrices().stream()
                .collect(Collectors.groupingBy(HospitalPrice::hospitalId));
    }

    public List<City> getPublishedCities() {
        return cityRepository.findCitiesWithPublishedHospitals();
    }

    public record HomeCityHub(String slug, String name, long publishedCount) {}

    public List<HomeCityHub> getPublishedCityHubs() {
        return getPublishedCities().stream()
                .map(c -> new HomeCityHub(
                        c.getSlug(),
                        c.getName(),
                        hospitalRepository.countByCityIdAndStatus(c.getId(), HospitalStatus.PUBLISHED)))
                .toList();
    }

    public List<Treatment> getAllTreatments() {
        return treatmentRepository.findAllByOrderByCategoryAscNameAsc().stream()
                .sorted(Comparator.comparing(Treatment::getCategory).thenComparing(Treatment::getName))
                .toList();
    }

    public Map<TreatmentCategory, List<Treatment>> getGroupedTreatments() {
        Map<TreatmentCategory, List<Treatment>> grouped = new LinkedHashMap<>();
        for (TreatmentCategory cat : TreatmentCategory.values()) {
            grouped.put(cat, new ArrayList<>());
        }
        for (Treatment t : getAllTreatments()) {
            grouped.computeIfAbsent(t.getCategory(), k -> new ArrayList<>()).add(t);
        }
        grouped.entrySet().removeIf(e -> e.getValue().isEmpty());
        return grouped;
    }

    public PriceDisplay formatPriceDisplay(Integer minInr, Integer maxInr, boolean priceOnRequest, String currency) {
        if (priceOnRequest || minInr == null) {
            return new PriceDisplay(null, "Price on request", "", true);
        }
        String normCurrency = CurrencyService.normalizeCurrency(currency);
        long convMin = currencyService.convertInr(minInr, normCurrency);
        if (maxInr != null && maxInr > minInr) {
            long convMax = currencyService.convertInr(maxInr, normCurrency);
            String convRange = "from " + currencyService.formatAmount(convMin, normCurrency)
                    + " to " + currencyService.formatAmount(convMax, normCurrency);
            String inrRange = "from " + currencyService.formatInr(minInr)
                    + " to " + currencyService.formatInr(maxInr);
            return new PriceDisplay(convMin, convRange, inrRange, false);
        }
        return new PriceDisplay(
                convMin,
                currencyService.formatAmount(convMin, normCurrency),
                currencyService.formatInr(minInr),
                false
        );
    }

    public Optional<Hospital> getPublishedHospitalBySlug(String slug) {
        Optional<Hospital> opt = hospitalRepository.findBySlugAndStatus(slug, HospitalStatus.PUBLISHED);
        opt.ifPresent(this::initializeAssociations);
        return opt;
    }

    public List<Stay> getStaysForHospitalOrCity(Hospital hospital) {
        List<Stay> hospitalStays = stayRepository.findByHospitalIdOrderByDistanceKmAsc(hospital.getId());
        if (!hospitalStays.isEmpty()) {
            return hospitalStays;
        }
        return stayRepository.findByCityIdOrderByDistanceKmAsc(hospital.getCity().getId());
    }

    public List<CityTour> getToursForCity(Long cityId) {
        return cityTourRepository.findByCityIdOrderByTypeAscPriceInrAsc(cityId);
    }

    /**
     * Returns PUBLISHED hospitals filtered by optional citySlug and treatmentSlug
     * for the quote form's multi-select preferred hospitals checklist.
     */
    public List<HospitalOptionDto> getHospitalOptions(String citySlug, String treatmentSlug, String currency) {
        String normCurrency = CurrencyService.normalizeCurrency(currency);
        List<Hospital> published = (citySlug != null && !citySlug.isBlank())
                ? cityRepository.findBySlug(citySlug.trim())
                        .map(c -> hospitalRepository.findByCityIdAndStatusOrderByNameAsc(c.getId(), HospitalStatus.PUBLISHED))
                        .orElse(List.of())
                : hospitalRepository.findPublishedWithCityOrderByNameAsc();

        Map<Long, List<HospitalPrice>> pricesByHospital = fetchPricesByHospital();
        List<HospitalOptionDto> out = new ArrayList<>();
        for (Hospital h : published) {
            List<HospitalPrice> hospPrices = pricesByHospital.getOrDefault(h.getId(), List.of());
            HospitalPrice matched = null;
            if (treatmentSlug != null && !treatmentSlug.isBlank()) {
                matched = hospPrices.stream()
                        .filter(hp -> hp.treatmentSlug().equalsIgnoreCase(treatmentSlug.trim()))
                        .findFirst()
                        .orElse(null);
                if (matched == null) {
                    continue;
                }
            } else if (!hospPrices.isEmpty()) {
                matched = hospPrices.stream()
                        .filter(hp -> !hp.priceOnRequest() && hp.priceInr() != null)
                        .min(Comparator.comparing(HospitalPrice::priceInr))
                        .orElse(hospPrices.get(0));
            }

            PriceDisplay display = matched != null
                    ? formatPriceDisplay(matched.priceInr(), matched.priceMaxInr(), matched.priceOnRequest(), normCurrency)
                    : new PriceDisplay(null, "—", "", false);

            out.add(new HospitalOptionDto(
                    h.getId(),
                    h.getSlug(),
                    h.getName(),
                    h.getCity().getSlug(),
                    h.getCity().getName(),
                    h.getCategory().getLabel(),
                    h.getCategory().name(),
                    h.getAccreditations(),
                    display.formattedConverted(),
                    display.formattedInr(),
                    display.priceOnRequest()
            ));
        }
        return out;
    }

    public Optional<HospitalFinderResponse> findHospitalsForCity(
            String citySlug,
            String treatmentSlug,
            String categoryFilter,
            Region region,
            String currency,
            String lang) {
        return findHospitalsForCity(citySlug, treatmentSlug, categoryFilter, null, region, currency, lang);
    }

    public Optional<HospitalFinderResponse> findHospitalsForCity(
            String citySlug,
            String treatmentSlug,
            String categoryFilter,
            String hospitalQuery,
            Region region,
            String currency,
            String lang) {

        Optional<City> cityOpt = cityRepository.findBySlug(citySlug);
        if (cityOpt.isEmpty() || !cityOpt.get().isActive()) {
            return Optional.empty();
        }
        City city = cityOpt.get();
        String normCurrency = CurrencyService.normalizeCurrency(currency);
        Set<String> highlightKeys = regionService.getMeta(region).highlightFacilities();

        List<Treatment> allTreatments = getAllTreatments();
        String selectedTreatmentSlug = resolveSelectedTreatmentSlug(treatmentSlug, allTreatments);

        List<TreatmentHeaderDto> treatmentHeaders = allTreatments.stream()
                .map(t -> new TreatmentHeaderDto(
                        t.getId(),
                        t.getSlug(),
                        t.getLocalizedName(lang),
                        t.getSlug().equalsIgnoreCase(selectedTreatmentSlug),
                        t.getCategory().getLocalizedLabel(lang),
                        t.isTransplant()
                ))
                .toList();

        List<Hospital> hospitals = hospitalRepository.findByCityIdAndStatusOrderByNameAsc(
                city.getId(), HospitalStatus.PUBLISHED);
        Map<Long, List<HospitalPrice>> pricesByHospital = fetchPricesByHospital();

        String normalizedHospitalQuery = (hospitalQuery != null && !hospitalQuery.isBlank())
                ? hospitalQuery.trim().toLowerCase(java.util.Locale.ROOT)
                : null;

        List<HospitalItemDto> items = new ArrayList<>();
        for (Hospital h : hospitals) {
            if (normalizedHospitalQuery != null) {
                String nLower = h.getName() != null ? h.getName().toLowerCase(java.util.Locale.ROOT) : "";
                String locLower = h.getLocality() != null ? h.getLocality().toLowerCase(java.util.Locale.ROOT) : "";
                String addrLower = h.getAddress() != null ? h.getAddress().toLowerCase(java.util.Locale.ROOT) : "";
                if (!nLower.contains(normalizedHospitalQuery)
                        && !locLower.contains(normalizedHospitalQuery)
                        && !addrLower.contains(normalizedHospitalQuery)) {
                    continue;
                }
            }
            boolean verifiedMetrics = h.isMetricsVerified();
            HospitalCategory computedCategory = h.getCategory();
            if (categoryFilter != null && !categoryFilter.isBlank()
                    && (!verifiedMetrics || !computedCategory.name().equalsIgnoreCase(categoryFilter.trim()))) {
                continue;
            }

            List<HospitalPrice> hospPrices = pricesByHospital.getOrDefault(h.getId(), List.of());
            Map<Long, HospitalPrice> byTreatmentId = hospPrices.stream()
                    .collect(Collectors.toMap(HospitalPrice::treatmentId, Function.identity(), (a, b) -> a));

            // If a treatment filter is actively chosen, exclude hospitals that don't offer it
            if (treatmentSlug != null && !treatmentSlug.isBlank()) {
                boolean offersSelected = hospPrices.stream()
                        .anyMatch(hp -> hp.treatmentSlug().equalsIgnoreCase(treatmentSlug.trim()));
                if (!offersSelected) {
                    continue;
                }
            }

            List<TreatmentPriceDto> prices = new ArrayList<>();
            Integer sortPrice = Integer.MAX_VALUE;
            for (Treatment t : allTreatments) {
                HospitalPrice hp = byTreatmentId.get(t.getId());
                if (hp != null) {
                    PriceDisplay display = formatPriceDisplay(
                            hp.priceInr(), hp.priceMaxInr(), hp.priceOnRequest(), normCurrency);
                    String updatedDate = hp.lastUpdatedAt() != null
                            ? hp.lastUpdatedAt().toLocalDate().toString()
                            : "";
                    prices.add(new TreatmentPriceDto(
                            t.getId(),
                            t.getSlug(),
                            hp.priceInr(),
                            hp.priceMaxInr(),
                            display.priceOnRequest(),
                            display.convertedMin(),
                            display.formattedConverted(),
                            display.formattedInr(),
                            hp.sourceNote(),
                            hp.samplePrice(),
                            hp.stale(),
                            updatedDate,
                            hp.stayDays(),
                            hp.recoveryDays()
                    ));
                    if (!display.priceOnRequest() && hp.priceInr() != null) {
                        if (t.getSlug().equalsIgnoreCase(selectedTreatmentSlug)) {
                            sortPrice = hp.priceInr();
                        } else if (sortPrice == Integer.MAX_VALUE) {
                            sortPrice = hp.priceInr();
                        }
                    }
                } else {
                    prices.add(new TreatmentPriceDto(
                            t.getId(), t.getSlug(), null, null, false, null, "—", "", null, false, false, "", null, null));
                }
            }

            // Sort facility tags so region-highlighted amenities appear first
            List<FacilityTagDto> facilityTags = h.getFacilities().stream()
                    .map(f -> new FacilityTagDto(
                            f.getKey(),
                            f.getLocalizedLabel(lang),
                            highlightKeys.contains(f.getKey())
                    ))
                    .sorted(Comparator.comparing(FacilityTagDto::highlighted).reversed()
                            .thenComparing(FacilityTagDto::label))
                    .toList();

            String coverPhoto = h.getPhotos().stream()
                    .filter(HospitalPhoto::isCover)
                    .map(HospitalPhoto::getPath)
                    .findFirst()
                    .orElseGet(() -> h.getPhotos().isEmpty()
                            ? null
                            : h.getPhotos().get(0).getPath());

            items.add(new HospitalItemDto(
                    h.getId(),
                    h.getSlug(),
                    h.getName(),
                    verifiedMetrics ? computedCategory.getLabel() : null,
                    verifiedMetrics ? computedCategory.name() : null,
                    verifiedMetrics ? h.getAccreditations() : List.of(),
                    verifiedMetrics ? h.getRating() : null,
                    verifiedMetrics ? h.getBeds() : null,
                    coverPhoto,
                    h.isSampleData(),
                    facilityTags,
                    prices,
                    sortPrice,
                    h.getAddress(),
                    h.getLatitude(),
                    h.getLongitude(),
                    city.getName(),
                    h.getLocality(),
                    h.getDataSource(),
                    verifiedMetrics
            ));
        }

        // Sort low-to-high by price
        items.sort(Comparator.comparing(HospitalItemDto::sortPriceInr));

        CostComparisonDto comparison = buildCostComparison(selectedTreatmentSlug, region, normCurrency, lang)
                .orElse(null);
        TourismCityDto tourism = buildTourismForCity(city, normCurrency);
        boolean hasTransplantSelected = treatmentSlug != null && !treatmentSlug.isBlank()
                && allTreatments.stream()
                        .anyMatch(t -> t.getSlug().equalsIgnoreCase(selectedTreatmentSlug) && t.isTransplant());

        return Optional.of(new HospitalFinderResponse(
                city.getSlug(),
                city.getName(),
                normCurrency,
                treatmentHeaders,
                items,
                comparison,
                tourism,
                hasTransplantSelected,
                TRANSPLANT_LEGAL_NOTICE
        ));
    }

    public Optional<CostComparisonDto> buildCostComparison(
            String treatmentSlug,
            Region region,
            String currency,
            String lang) {
        if (treatmentSlug == null || treatmentSlug.isBlank()) {
            return Optional.empty();
        }
        Optional<Treatment> tOpt = treatmentRepository.findBySlug(treatmentSlug.trim());
        if (tOpt.isEmpty()) {
            return Optional.empty();
        }
        Treatment treatment = tOpt.get();
        Integer cheapestInr = findCheapestPublishedPriceInr(treatment.getId());
        Region lookupRegion = (region == Region.OTHER) ? Region.WEST : region;
        Optional<HomeCost> homeCostOpt = homeCostRepository.findByTreatmentIdAndRegion(treatment.getId(), lookupRegion);

        if (cheapestInr == null || homeCostOpt.isEmpty()) {
            return Optional.empty();
        }

        String normCurrency = CurrencyService.normalizeCurrency(currency);
        int homeUsd = homeCostOpt.get().getCostUsd();
        long homeConverted = currencyService.convertUsdToTarget(homeUsd, normCurrency);
        long homeInr = currencyService.convertUsdToInr(homeUsd);
        long indiaConverted = currencyService.convertInr(cheapestInr, normCurrency);

        int savings = 0;
        if (homeInr > 0 && cheapestInr < homeInr) {
            savings = (int) Math.round(((double) (homeInr - cheapestInr) / homeInr) * 100.0);
        }

        String regionLabel = switch (region) {
            case AFRICA -> "Africa";
            case MIDDLE_EAST -> "Middle East";
            case WEST -> "USA / UK";
            case SOUTH_ASIA -> "India's neighbours";
            case OTHER -> "USA / UK Benchmark";
        };

        return Optional.of(new CostComparisonDto(
                treatment.getSlug(),
                treatment.getLocalizedName(lang),
                regionLabel,
                normCurrency,
                homeConverted,
                currencyService.formatAmount(homeConverted, normCurrency),
                currencyService.formatInr(homeInr),
                indiaConverted,
                currencyService.formatAmount(indiaConverted, normCurrency),
                currencyService.formatInr(cheapestInr),
                savings
        ));
    }

    public TourismCityDto buildTourismForCity(City city, String currency) {
        String normCurrency = CurrencyService.normalizeCurrency(currency);
        List<CityTour> tours = cityTourRepository.findActiveByCityIdOrderByTypeAscPriceInrAsc(city.getId());

        List<TourItemDto> inCity = tours.stream()
                .filter(t -> t.getType() == TourType.IN_CITY)
                .map(t -> toTourDto(t, normCurrency))
                .toList();

        List<TourItemDto> outOfCity = tours.stream()
                .filter(t -> t.getType() == TourType.OUT_OF_CITY)
                .map(t -> toTourDto(t, normCurrency))
                .toList();

        List<StayItemDto> stays = stayRepository.findByCityIdOrderByDistanceKmAsc(city.getId())
                .stream()
                .map(s -> {
                    long conv = currencyService.convertInr(s.getPricePerNightInr(), normCurrency);
                    return new StayItemDto(
                            s.getId(),
                            s.getName(),
                            s.getType().name(),
                            s.getDistanceKm(),
                            s.getPricePerNightInr(),
                            currencyService.formatAmount(conv, normCurrency),
                            currencyService.formatInr(s.getPricePerNightInr())
                    );
                })
                .toList();

        return new TourismCityDto(city.getSlug(), city.getName(), inCity, outOfCity, stays);
    }

    public List<String> getQuoteAddonOptions(String citySlug, String currency) {
        String normCurrency = CurrencyService.normalizeCurrency(currency);
        List<String> options = new ArrayList<>();
        options.add("Hotel / Recovery Stay");
        options.add("Serviced Apartment");
        options.add("Airport Pickup (Standard)");
        options.add("Wheelchair-Friendly Airport Transfer");
        options.add("Medical Interpreter & Halal / Custom Meals");

        List<CityTour> activeTours = (citySlug != null && !citySlug.isBlank())
                ? cityTourRepository.findActiveWithCityByCitySlug(citySlug.trim())
                : cityTourRepository.findAllActiveWithCity();

        for (CityTour tour : activeTours) {
            long conv = currencyService.convertInr(tour.getPriceInr(), normCurrency);
            String typeLabel = tour.getType() == TourType.IN_CITY ? "In city" : "Out of city";
            options.add("Tour: " + tour.getName() + " (" + tour.getCity().getName()
                    + " — " + typeLabel + " · " + currencyService.formatAmount(conv, normCurrency) + ")");
        }
        return options;
    }

    private TourItemDto toTourDto(CityTour tour, String currency) {
        long conv = currencyService.convertInr(tour.getPriceInr(), currency);
        return new TourItemDto(
                tour.getId(),
                tour.getName(),
                tour.getType().name(),
                tour.getRecoveryLevel().name(),
                tour.isCompanionFriendly(),
                tour.getPriceInr(),
                currencyService.formatAmount(conv, currency),
                currencyService.formatInr(tour.getPriceInr()),
                tour.getDescription(),
                tour.getDuration()
        );
    }

    private String resolveSelectedTreatmentSlug(String requested, List<Treatment> allTreatments) {
        if (requested != null && !requested.isBlank()) {
            return requested.trim();
        }
        return allTreatments.stream()
                .filter(t -> "knee-replacement".equalsIgnoreCase(t.getSlug()))
                .map(Treatment::getSlug)
                .findFirst()
                .orElseGet(() -> allTreatments.stream()
                        .filter(t -> !t.isTransplant())
                        .map(Treatment::getSlug)
                        .findFirst()
                        .orElse(allTreatments.isEmpty() ? "" : allTreatments.get(0).getSlug()));
    }

    private void initializeAssociations(Hospital h) {
        h.getCity().getName();
        h.getTreatments().forEach(ht -> ht.getTreatment().getName());
        h.getDoctors().size();
        h.getFacilities().size();
        h.getLanguages().size();
        h.getPhotos().size();
    }
}
