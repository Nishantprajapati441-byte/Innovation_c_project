package com.carejourney.service;

import com.carejourney.dto.CityTourForm;
import com.carejourney.entity.AuditAction;
import com.carejourney.entity.City;
import com.carejourney.entity.CityTour;
import com.carejourney.entity.TourType;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.CityTourRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * Handles searching, filtering, creating, updating, and deleting CityTour entries
 * while recording CREATE/UPDATE/DELETE actions in the admin audit log.
 */
@Service
public class AdminTourService {

    private final CityTourRepository cityTourRepository;
    private final CityRepository cityRepository;
    private final AdminAuditService auditService;

    public AdminTourService(
            CityTourRepository cityTourRepository,
            CityRepository cityRepository,
            AdminAuditService auditService) {
        this.cityTourRepository = cityTourRepository;
        this.cityRepository = cityRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<CityTour> findFiltered(Long cityId, String typeFilter, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        TourType type = parseType(typeFilter);

        return cityTourRepository.findAllWithCity().stream()
                .filter(t -> cityId == null || (t.getCity() != null && cityId.equals(t.getCity().getId())))
                .filter(t -> type == null || t.getType() == type)
                .filter(t -> {
                    if (q.isEmpty()) {
                        return true;
                    }
                    return (t.getName() != null && t.getName().toLowerCase(Locale.ROOT).contains(q))
                            || (t.getDescription() != null && t.getDescription().toLowerCase(Locale.ROOT).contains(q))
                            || (t.getCity() != null && t.getCity().getName().toLowerCase(Locale.ROOT).contains(q));
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CityTour> findByCityId(Long cityId) {
        return cityTourRepository.findByCityIdOrderByTypeAscPriceInrAsc(cityId);
    }

    @Transactional(readOnly = true)
    public CityTourForm loadFormForEdit(Long tourId) {
        CityTour tour = cityTourRepository.findById(tourId)
                .orElseThrow(() -> new IllegalArgumentException("Tour not found."));
        CityTourForm form = new CityTourForm();
        form.setId(tour.getId());
        form.setCityId(tour.getCity().getId());
        form.setName(tour.getName());
        form.setType(tour.getType());
        form.setRecoveryLevel(tour.getRecoveryLevel());
        form.setPriceInr(tour.getPriceInr());
        form.setDescription(tour.getDescription());
        form.setDuration(tour.getDuration());
        form.setActive(tour.isActive());
        form.setCompanionFriendly(tour.isCompanionFriendly());
        return form;
    }

    @Transactional
    public CityTour saveTour(CityTourForm form) {
        City city = cityRepository.findById(form.getCityId())
                .orElseThrow(() -> new IllegalArgumentException("Selected city not found."));

        boolean isCreate = form.getId() == null;
        CityTour tour = isCreate
                ? new CityTour()
                : cityTourRepository.findById(form.getId())
                        .orElseThrow(() -> new IllegalArgumentException("Tour not found."));

        tour.setCity(city);
        tour.setName(form.getName().trim());
        tour.setType(form.getType());
        tour.setRecoveryLevel(form.getRecoveryLevel());
        tour.setPriceInr(form.getPriceInr());
        tour.setDescription(blankToNull(form.getDescription()));
        tour.setDuration(blankToNull(form.getDuration()));
        tour.setActive(form.isActive());
        tour.setCompanionFriendly(form.isCompanionFriendly());

        CityTour saved = cityTourRepository.save(tour);
        auditService.record(
                isCreate ? AuditAction.CREATE : AuditAction.UPDATE,
                "CityTour",
                saved.getId(),
                city.getName() + ": " + saved.getName() + " (" + saved.getType().name()
                        + ", INR " + saved.getPriceInr() + ", active=" + saved.isActive() + ")"
        );
        return saved;
    }

    @Transactional
    public void deleteTour(Long id) {
        CityTour tour = cityTourRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tour not found."));
        String cityName = tour.getCity() != null ? tour.getCity().getName() : "";
        String tourName = tour.getName();
        cityTourRepository.delete(tour);
        auditService.record(
                AuditAction.DELETE,
                "CityTour",
                id,
                "Deleted tour: " + tourName + (cityName.isEmpty() ? "" : " (" + cityName + ")")
        );
    }

    private TourType parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return TourType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }
}
