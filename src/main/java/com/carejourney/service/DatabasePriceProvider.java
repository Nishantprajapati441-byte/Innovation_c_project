package com.carejourney.service;

import com.carejourney.dto.HospitalPrice;
import com.carejourney.entity.HospitalTreatment;
import com.carejourney.repository.HospitalTreatmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Default PriceProvider backed by the CareJourney JPA database,
 * reading tariffs for PUBLISHED hospitals only.
 */
@Service
@Transactional(readOnly = true)
public class DatabasePriceProvider implements PriceProvider {

    private final HospitalTreatmentRepository hospitalTreatmentRepository;

    public DatabasePriceProvider(HospitalTreatmentRepository hospitalTreatmentRepository) {
        this.hospitalTreatmentRepository = hospitalTreatmentRepository;
    }

    @Override
    public List<HospitalPrice> fetchPrices() {
        return hospitalTreatmentRepository.findAllPublishedWithHospitalAndTreatment().stream()
                .map(this::toHospitalPrice)
                .toList();
    }

    private HospitalPrice toHospitalPrice(HospitalTreatment ht) {
        return new HospitalPrice(
                ht.getHospital().getId(),
                ht.getHospital().getSlug(),
                ht.getTreatment().getId(),
                ht.getTreatment().getSlug(),
                ht.getTreatment().getName(),
                ht.getTreatment().getNameFr(),
                ht.getTreatment().getNameAr(),
                ht.getTreatment().isTransplant(),
                ht.getPriceInr(),
                ht.getPriceMaxInr(),
                ht.isPriceOnRequest(),
                ht.getSourceNote(),
                ht.isSamplePrice(),
                ht.isStale(),
                ht.getLastUpdatedAt(),
                ht.getStayDays(),
                ht.getRecoveryDays()
        );
    }
}
