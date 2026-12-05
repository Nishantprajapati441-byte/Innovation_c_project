package com.carejourney;

import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalCategory;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies Phase 2 JPA entities, relationships, auto-computed hospital categories,
 * Spring Data JPA repositories, and CommandLineRunner seed data.
 */
@SpringBootTest
@Transactional
class Phase2DataIntegrationTests {

    @Autowired private CityRepository cityRepository;
    @Autowired private TreatmentRepository treatmentRepository;
    @Autowired private FacilityRepository facilityRepository;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private HospitalTreatmentRepository hospitalTreatmentRepository;
    @Autowired private StayRepository stayRepository;
    @Autowired private CityTourRepository cityTourRepository;
    @Autowired private HomeCostRepository homeCostRepository;
    @Autowired private ExchangeRateRepository exchangeRateRepository;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private SiteSettingRepository siteSettingRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private com.carejourney.config.DataInitializer dataInitializer;

    @Test
    void seedDataCountsArePopulatedAndIdempotent() throws Exception {
        assertThat(cityRepository.count()).isEqualTo(6);
        assertThat(treatmentRepository.count()).isEqualTo(32);
        assertThat(facilityRepository.count()).isEqualTo(7);
        assertThat(hospitalRepository.count()).isEqualTo(31); // 6 initial sample + 25 Phase 15 demo hospitals
        assertThat(hospitalRepository.countByDataSource(Hospital.SOURCE_DEMO)).isEqualTo(25);
        assertThat(hospitalTreatmentRepository.count()).isGreaterThan(24);
        assertThat(stayRepository.count()).isEqualTo(6);
        assertThat(cityTourRepository.count()).isEqualTo(18);
        assertThat(homeCostRepository.count()).isGreaterThanOrEqualTo(12);
        assertThat(exchangeRateRepository.count()).isEqualTo(9);
        assertThat(siteSettingRepository.existsById(1L)).isTrue();

        long beforeHospitals = hospitalRepository.count();
        long beforeHospitalTreatments = hospitalTreatmentRepository.count();
        long beforeHomeCosts = homeCostRepository.count();
        dataInitializer.run();
        assertThat(treatmentRepository.count()).isEqualTo(32);
        assertThat(hospitalRepository.count()).isEqualTo(beforeHospitals);
        assertThat(hospitalTreatmentRepository.count()).isEqualTo(beforeHospitalTreatments);
        assertThat(homeCostRepository.count()).isEqualTo(beforeHomeCosts);
    }

    @Test
    void adminUserIsSeededWithBcryptPassword() {
        var admin = adminUserRepository.findByEmailIgnoreCase("admin@carejourney.in").orElseThrow();
        assertThat(admin.getRole()).isEqualTo("ROLE_ADMIN");
        assertThat(admin.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches("Care@Journey#2026", admin.getPasswordHash())).isTrue();
    }

    @Test
    void hospitalCategoryIsAutoAssignedOnSaveAndUpdate() {
        City delhi = cityRepository.findBySlug("delhi").orElseThrow();

        Hospital h = new Hospital();
        h.setName("Category Test Hospital");
        h.setSlug("category-test-hospital");
        h.setCity(delhi);
        h.setAddress("Test Road");
        h.setJciAccredited(false);
        h.setNabhAccredited(true);
        h.setRating(new BigDecimal("4.20"));
        h.setBeds(120);
        h.setStatus(HospitalStatus.DRAFT);

        Hospital saved = hospitalRepository.saveAndFlush(h);
        assertThat(saved.getCategory()).isEqualTo(HospitalCategory.VALUE);

        saved.setRating(new BigDecimal("4.60"));
        saved = hospitalRepository.saveAndFlush(saved);
        assertThat(saved.getCategory()).isEqualTo(HospitalCategory.STANDARD);

        saved.setJciAccredited(true);
        saved = hospitalRepository.saveAndFlush(saved);
        assertThat(saved.getCategory()).isEqualTo(HospitalCategory.PREMIUM);
    }

    @Test
    void citiesWithPublishedHospitalsExcludesDraftOnlyCity() {
        City jaipur = new City();
        jaipur.setName("Jaipur");
        jaipur.setSlug("jaipur");
        jaipur.setCountry("India");
        jaipur.setActive(true);
        jaipur = cityRepository.save(jaipur);

        Hospital draftOnly = new Hospital();
        draftOnly.setName("Draft Jaipur Clinic");
        draftOnly.setSlug("draft-jaipur-clinic");
        draftOnly.setCity(jaipur);
        draftOnly.setAddress("MI Road");
        draftOnly.setStatus(HospitalStatus.DRAFT);
        hospitalRepository.save(draftOnly);

        List<City> publishedCities = cityRepository.findCitiesWithPublishedHospitals();
        assertThat(publishedCities).extracting(City::getSlug)
                .containsExactlyInAnyOrder("delhi", "lucknow", "chennai", "mumbai", "bangalore")
                .doesNotContain("jaipur");
    }
}
