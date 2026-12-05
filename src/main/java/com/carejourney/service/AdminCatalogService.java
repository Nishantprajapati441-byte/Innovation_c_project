package com.carejourney.service;

import com.carejourney.entity.*;
import com.carejourney.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Provides transactional CRUD operations for Cities, Treatments, City Tours,
 * Recovery Stays, and indicative Home-Country Costs in the admin panel.
 */
@Service
@Transactional
public class AdminCatalogService {

    private final CityRepository cityRepository;
    private final TreatmentRepository treatmentRepository;
    private final CityTourRepository cityTourRepository;
    private final StayRepository stayRepository;
    private final HomeCostRepository homeCostRepository;
    private final HospitalRepository hospitalRepository;
    private final AdminAuditService auditService;

    public AdminCatalogService(
            CityRepository cityRepository,
            TreatmentRepository treatmentRepository,
            CityTourRepository cityTourRepository,
            StayRepository stayRepository,
            HomeCostRepository homeCostRepository,
            HospitalRepository hospitalRepository,
            AdminAuditService auditService) {
        this.cityRepository = cityRepository;
        this.treatmentRepository = treatmentRepository;
        this.cityTourRepository = cityTourRepository;
        this.stayRepository = stayRepository;
        this.homeCostRepository = homeCostRepository;
        this.hospitalRepository = hospitalRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<City> allCities() {
        return cityRepository.findAllByOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public City getCityById(Long id) {
        return cityRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("City not found."));
    }

    @Transactional(readOnly = true)
    public long countHospitalsInCity(Long cityId) {
        return hospitalRepository.countByCityId(cityId);
    }

    @Transactional(readOnly = true)
    public long countToursInCity(Long cityId) {
        return cityTourRepository.countByCityId(cityId);
    }

    @Transactional(readOnly = true)
    public List<Treatment> allTreatments() {
        return treatmentRepository.findAllByOrderByCategoryAscNameAsc();
    }

    @Transactional(readOnly = true)
    public List<CityTour> allTours() {
        List<CityTour> list = cityTourRepository.findAllByOrderByCityNameAscTypeAscNameAsc();
        list.forEach(t -> t.getCity().getName());
        return list;
    }

    @Transactional(readOnly = true)
    public List<Stay> allStays() {
        List<Stay> list = stayRepository.findAllByOrderByCityNameAscNameAsc();
        list.forEach(s -> {
            s.getCity().getName();
            if (s.getHospital() != null) s.getHospital().getName();
        });
        return list;
    }

    @Transactional(readOnly = true)
    public List<HomeCost> allHomeCosts() {
        List<HomeCost> list = homeCostRepository.findAllByOrderByTreatmentNameAscRegionAsc();
        list.forEach(hc -> hc.getTreatment().getName());
        return list;
    }

    public City saveCity(String name, String country) {
        String slug = AdminHospitalService.slugify(name);
        City c = cityRepository.findBySlug(slug).orElseGet(City::new);
        c.setName(name.trim());
        c.setSlug(slug);
        c.setCountry(country != null && !country.isBlank() ? country.trim() : "India");
        c.setActive(true);
        return cityRepository.save(c);
    }

    public void toggleCityActive(Long id) {
        City c = cityRepository.findById(id).orElseThrow();
        c.setActive(!c.isActive());
        cityRepository.save(c);
        auditService.record(AuditAction.UPDATE, "City", c.getId(),
                c.getName() + " active=" + c.isActive());
    }

    public void deleteCity(Long id) {
        City c = cityRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("City not found."));
        long hospitals = hospitalRepository.countByCityId(id);
        long tours = cityTourRepository.countByCityId(id);
        if (hospitals > 0 || tours > 0) {
            throw new IllegalStateException(
                    "This city has " + hospitals + " hospitals and " + tours + " tours. Remove or move them first");
        }
        long stays = stayRepository.countByCityId(id);
        if (stays > 0) {
            throw new IllegalStateException(
                    "This city still has " + stays + " stays. Remove them first or deactivate the city instead.");
        }
        String cityName = c.getName();
        cityRepository.delete(c);
        auditService.record(AuditAction.DELETE, "City", id, "Deleted city: " + cityName);
    }

    public Treatment saveTreatment(String name, String nameFr, String nameAr) {
        return saveTreatment(name, nameFr, nameAr, TreatmentCategory.ORTHOPEDIC);
    }

    public Treatment saveTreatment(String name, String nameFr, String nameAr, TreatmentCategory category) {
        String slug = AdminHospitalService.slugify(name);
        Treatment t = treatmentRepository.findBySlug(slug).orElseGet(Treatment::new);
        t.setName(name.trim());
        t.setSlug(slug);
        t.setNameFr(nameFr != null && !nameFr.isBlank() ? nameFr.trim() : name.trim());
        t.setNameAr(nameAr != null && !nameAr.isBlank() ? nameAr.trim() : name.trim());
        t.setCategory(category != null ? category : TreatmentCategory.ORTHOPEDIC);
        return treatmentRepository.save(t);
    }

    public void deleteTreatment(Long id) {
        treatmentRepository.deleteById(id);
    }

    public CityTour saveTour(Long cityId, String name, TourType type, RecoveryLevel level, int priceInr, boolean companionFriendly) {
        City city = cityRepository.findById(cityId).orElseThrow();
        CityTour tour = new CityTour();
        tour.setCity(city);
        tour.setName(name.trim());
        tour.setType(type);
        tour.setRecoveryLevel(level);
        tour.setPriceInr(priceInr);
        tour.setCompanionFriendly(companionFriendly);
        CityTour saved = cityTourRepository.save(tour);
        auditService.record(AuditAction.CREATE, "CityTour", saved.getId(),
                city.getName() + ": " + saved.getName() + " (" + saved.getType().name() + ", INR " + saved.getPriceInr() + ")");
        return saved;
    }

    public void deleteTour(Long id) {
        CityTour tour = cityTourRepository.findById(id).orElse(null);
        cityTourRepository.deleteById(id);
        if (tour != null) {
            auditService.record(AuditAction.DELETE, "CityTour", id, "Deleted tour: " + tour.getName());
        }
    }

    public Stay saveStay(Long cityId, Long hospitalId, String name, StayType type, int pricePerNightInr, BigDecimal distanceKm) {
        City city = cityRepository.findById(cityId).orElseThrow();
        Stay stay = new Stay();
        stay.setCity(city);
        if (hospitalId != null) {
            hospitalRepository.findById(hospitalId).ifPresent(stay::setHospital);
        }
        stay.setName(name.trim());
        stay.setType(type);
        stay.setPricePerNightInr(pricePerNightInr);
        stay.setDistanceKm(distanceKm != null ? distanceKm : BigDecimal.ONE);
        return stayRepository.save(stay);
    }

    public void deleteStay(Long id) {
        stayRepository.deleteById(id);
    }

    public HomeCost saveHomeCost(Long treatmentId, Region region, int costUsd) {
        Treatment treatment = treatmentRepository.findById(treatmentId).orElseThrow();
        HomeCost hc = homeCostRepository.findByTreatmentIdAndRegion(treatmentId, region)
                .orElseGet(HomeCost::new);
        hc.setTreatment(treatment);
        hc.setRegion(region);
        hc.setCostUsd(costUsd);
        hc.setSampleData(false);
        return homeCostRepository.save(hc);
    }
}
