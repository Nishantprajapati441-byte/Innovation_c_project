package com.carejourney.config;

import com.carejourney.entity.City;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import com.carejourney.repository.CityRepository;
import com.carejourney.repository.HospitalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repeatable, idempotent seeder that populates 25 CareJourney competition demo hospitals
 * across 5 Indian cities (Bangalore, Chennai, Delhi, Lucknow, Mumbai — 5 per city).
 * <p>
 * Demo records are stored strictly as CareJourney {@code DEMO} sample entries
 * (never labeled as external Geoapify results, and never overwriting existing hospitals).
 */
@Component
public class DemoHospitalSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoHospitalSeeder.class);

    public record DemoHospitalSpec(
            String cityName,
            String citySlug,
            String name,
            String slug,
            String locality,
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {}

    public static final List<DemoHospitalSpec> DEMO_HOSPITALS = List.of(
            // BANGALORE (5)
            new DemoHospitalSpec("Bangalore", "bangalore",
                    "Manipal Hospital — Old Airport Road", "manipal-hospital-old-airport-road-bangalore-demo",
                    "Old Airport Road", "HAL Old Airport Road, Kodihalli, Bengaluru, Karnataka",
                    new BigDecimal("12.9588000"), new BigDecimal("77.6491000")),
            new DemoHospitalSpec("Bangalore", "bangalore",
                    "Apollo Hospitals — Bannerghatta Road", "apollo-hospitals-bannerghatta-road-bangalore-demo",
                    "Bannerghatta Road", "Bannerghatta Road, Bilekahalli, Bengaluru, Karnataka",
                    new BigDecimal("12.8961000"), new BigDecimal("77.5983000")),
            new DemoHospitalSpec("Bangalore", "bangalore",
                    "Fortis Hospital — Bannerghatta Road", "fortis-hospital-bannerghatta-road-bangalore-demo",
                    "Bannerghatta Road", "Bannerghatta Road, Arekere, Bengaluru, Karnataka",
                    new BigDecimal("12.8948000"), new BigDecimal("77.5988000")),
            new DemoHospitalSpec("Bangalore", "bangalore",
                    "Narayana Health City — Bommasandra", "narayana-health-city-bommasandra-bangalore-demo",
                    "Bommasandra", "Hosur Road, Bommasandra Industrial Area, Bengaluru, Karnataka",
                    new BigDecimal("12.8189000"), new BigDecimal("77.6975000")),
            new DemoHospitalSpec("Bangalore", "bangalore",
                    "Aster CMI Hospital — Hebbal", "aster-cmi-hospital-hebbal-bangalore-demo",
                    "Hebbal", "Outer Ring Road, Sahakar Nagar, Hebbal, Bengaluru, Karnataka",
                    new BigDecimal("13.0545000"), new BigDecimal("77.5916000")),

            // CHENNAI (5)
            new DemoHospitalSpec("Chennai", "chennai",
                    "Apollo Hospitals — Greams Road", "apollo-hospitals-greams-road-chennai-demo",
                    "Greams Road", "Greams Lane, Off Greams Road, Thousand Lights, Chennai, Tamil Nadu",
                    new BigDecimal("13.0609000"), new BigDecimal("80.2545000")),
            new DemoHospitalSpec("Chennai", "chennai",
                    "Kauvery Hospital — Alwarpet", "kauvery-hospital-alwarpet-chennai-demo",
                    "Alwarpet", "TTK Road & Luz Church Road, Alwarpet, Chennai, Tamil Nadu",
                    new BigDecimal("13.0336000"), new BigDecimal("80.2505000")),
            new DemoHospitalSpec("Chennai", "chennai",
                    "SIMS Hospitals — Vadapalani", "sims-hospitals-vadapalani-chennai-demo",
                    "Vadapalani", "Jawaharlal Nehru Road, Vadapalani, Chennai, Tamil Nadu",
                    new BigDecimal("13.0497000"), new BigDecimal("80.2125000")),
            new DemoHospitalSpec("Chennai", "chennai",
                    "Apollo Speciality Hospitals — Teynampet", "apollo-speciality-hospitals-teynampet-chennai-demo",
                    "Teynampet", "320 Anna Salai, Teynampet, Chennai, Tamil Nadu",
                    new BigDecimal("13.0454000"), new BigDecimal("80.2579000")),
            new DemoHospitalSpec("Chennai", "chennai",
                    "MIOT International — Manapakkam", "miot-international-manapakkam-chennai-demo",
                    "Manapakkam", "Mount Poonamallee Road, Manapakkam, Chennai, Tamil Nadu",
                    new BigDecimal("13.0203000"), new BigDecimal("80.1847000")),

            // DELHI (5)
            new DemoHospitalSpec("Delhi", "delhi",
                    "All India Institute of Medical Sciences (AIIMS) — Ansari Nagar", "aiims-ansari-nagar-delhi-demo",
                    "Ansari Nagar", "Sri Aurobindo Marg, Ansari Nagar East, New Delhi, Delhi",
                    new BigDecimal("28.5650000"), new BigDecimal("77.2100000")),
            new DemoHospitalSpec("Delhi", "delhi",
                    "Indraprastha Apollo Hospitals — Sarita Vihar", "indraprastha-apollo-hospitals-sarita-vihar-delhi-demo",
                    "Sarita Vihar", "Sarita Vihar, Delhi Mathura Road, New Delhi, Delhi",
                    new BigDecimal("28.5411000"), new BigDecimal("77.2833000")),
            new DemoHospitalSpec("Delhi", "delhi",
                    "Sir Ganga Ram Hospital — Rajinder Nagar", "sir-ganga-ram-hospital-rajinder-nagar-delhi-demo",
                    "Rajinder Nagar", "Sir Ganga Ram Hospital Marg, Old Rajinder Nagar, New Delhi, Delhi",
                    new BigDecimal("28.6386000"), new BigDecimal("77.1895000")),
            new DemoHospitalSpec("Delhi", "delhi",
                    "Max Super Speciality Hospital — Saket", "max-super-speciality-hospital-saket-delhi-demo",
                    "Saket", "Press Enclave Marg, Saket District Centre, New Delhi, Delhi",
                    new BigDecimal("28.5334000"), new BigDecimal("77.2100000")),
            new DemoHospitalSpec("Delhi", "delhi",
                    "BLK-Max Super Speciality Hospital — Pusa Road", "blk-max-super-speciality-hospital-pusa-road-delhi-demo",
                    "Pusa Road", "Pusa Road, Rajendra Place, New Delhi, Delhi",
                    new BigDecimal("28.6443000"), new BigDecimal("77.1916000")),

            // LUCKNOW (5)
            new DemoHospitalSpec("Lucknow", "lucknow",
                    "Medanta Super Speciality Hospital — Sushant Golf City", "medanta-super-speciality-hospital-sushant-golf-city-lucknow-demo",
                    "Sushant Golf City", "Amar Shaheed Path, Sector A, Pocket 1, Sushant Golf City, Lucknow, Uttar Pradesh",
                    new BigDecimal("26.7773000"), new BigDecimal("80.9857000")),
            new DemoHospitalSpec("Lucknow", "lucknow",
                    "Max Super Speciality Hospital — Gomti Nagar", "max-super-speciality-hospital-gomti-nagar-lucknow-demo",
                    "Gomti Nagar", "Viraj Khand, Gomti Nagar, Lucknow, Uttar Pradesh",
                    new BigDecimal("26.8505000"), new BigDecimal("81.0243000")),
            new DemoHospitalSpec("Lucknow", "lucknow",
                    "SGPGIMS — Raebareli Road", "sgpgims-raebareli-road-lucknow-demo",
                    "Raebareli Road", "Raebareli Road, Sarojini Nagar, Lucknow, Uttar Pradesh",
                    new BigDecimal("26.7464000"), new BigDecimal("80.9361000")),
            new DemoHospitalSpec("Lucknow", "lucknow",
                    "King George's Medical University (KGMU) — Chowk", "kgmu-chowk-lucknow-demo",
                    "Chowk", "Shah Mina Road, Chowk, Lucknow, Uttar Pradesh",
                    new BigDecimal("26.8670000"), new BigDecimal("80.9159000")),
            new DemoHospitalSpec("Lucknow", "lucknow",
                    "Dr. Ram Manohar Lohia Institute of Medical Sciences — Vibhuti Khand", "rmlims-vibhuti-khand-lucknow-demo",
                    "Vibhuti Khand", "Vibhuti Khand, Gomti Nagar, Lucknow, Uttar Pradesh",
                    new BigDecimal("26.8689000"), new BigDecimal("80.9997000")),

            // MUMBAI (5)
            new DemoHospitalSpec("Mumbai", "mumbai",
                    "Kokilaben Dhirubhai Ambani Hospital — Andheri West", "kokilaben-dhirubhai-ambani-hospital-andheri-west-mumbai-demo",
                    "Andheri West", "Rao Saheb Achutrao Patwardhan Marg, Four Bungalows, Andheri West, Mumbai, Maharashtra",
                    new BigDecimal("19.1311000"), new BigDecimal("72.8251000")),
            new DemoHospitalSpec("Mumbai", "mumbai",
                    "P.D. Hinduja Hospital — Mahim", "pd-hinduja-hospital-mahim-mumbai-demo",
                    "Mahim", "Veer Savarkar Marg, Mahim West, Mumbai, Maharashtra",
                    new BigDecimal("19.0332000"), new BigDecimal("72.8386000")),
            new DemoHospitalSpec("Mumbai", "mumbai",
                    "Lilavati Hospital and Research Centre — Bandra West", "lilavati-hospital-bandra-west-mumbai-demo",
                    "Bandra West", "A-791, Bandra Reclamation, Bandra West, Mumbai, Maharashtra",
                    new BigDecimal("19.0510000"), new BigDecimal("72.8293000")),
            new DemoHospitalSpec("Mumbai", "mumbai",
                    "KEM Hospital — Parel", "kem-hospital-parel-mumbai-demo",
                    "Parel", "Acharya Donde Marg, Parel, Mumbai, Maharashtra",
                    new BigDecimal("19.0017000"), new BigDecimal("72.8418000")),
            new DemoHospitalSpec("Mumbai", "mumbai",
                    "Jaslok Hospital and Research Centre — Peddar Road", "jaslok-hospital-peddar-road-mumbai-demo",
                    "Peddar Road", "15 Dr. Deshmukh Marg, Peddar Road, Mumbai, Maharashtra",
                    new BigDecimal("18.9716000"), new BigDecimal("72.8099000"))
    );

    private final CityRepository cityRepository;
    private final HospitalRepository hospitalRepository;

    public DemoHospitalSeeder(CityRepository cityRepository, HospitalRepository hospitalRepository) {
        this.cityRepository = cityRepository;
        this.hospitalRepository = hospitalRepository;
    }

    @Transactional
    public int seedDemoHospitals() {
        Map<String, City> cityCache = new HashMap<>();
        int inserted = 0;

        for (DemoHospitalSpec spec : DEMO_HOSPITALS) {
            City city = cityCache.computeIfAbsent(spec.citySlug(), slug -> ensureActiveCity(spec.cityName(), slug));
            boolean exists = hospitalRepository.findBySlug(spec.slug()).isPresent()
                    || hospitalRepository.findByCityIdAndNameIgnoreCase(city.getId(), spec.name()).isPresent();
            if (exists) {
                continue;
            }

            Hospital hospital = new Hospital();
            hospital.setName(spec.name());
            hospital.setSlug(spec.slug());
            hospital.setCity(city);
            hospital.setLocality(spec.locality());
            hospital.setAddress(spec.address());
            hospital.setFormattedAddress(spec.address());
            hospital.setLatitude(spec.latitude());
            hospital.setLongitude(spec.longitude());
            hospital.setStatus(HospitalStatus.PUBLISHED);
            hospital.setSampleData(true);
            hospital.setDataSource(Hospital.SOURCE_DEMO);
            hospital.setMetricsVerified(Boolean.FALSE);
            // Persist non-null baseline values for DB constraints; unverified metrics are hidden in public API/UI.
            hospital.setRating(BigDecimal.ZERO);
            hospital.setBeds(0);
            hospital.setJciAccredited(false);
            hospital.setNabhAccredited(false);
            hospital.setDescription("CareJourney India competition demo hospital entry in "
                    + spec.locality() + ", " + city.getName()
                    + ". Selecting this hospital records a preference only; enquiries stay privately within CareJourney.");
            hospitalRepository.save(hospital);
            inserted++;
        }

        if (inserted > 0) {
            log.info("DemoHospitalSeeder inserted {} DEMO hospital records across 5 cities.", inserted);
        }
        return inserted;
    }

    private City ensureActiveCity(String name, String slug) {
        return cityRepository.findBySlug(slug)
                .map(existing -> {
                    if (!existing.isActive()) {
                        existing.setActive(true);
                        return cityRepository.save(existing);
                    }
                    return existing;
                })
                .orElseGet(() -> {
                    City city = new City();
                    city.setName(name);
                    city.setSlug(slug);
                    city.setCountry("India");
                    city.setActive(true);
                    return cityRepository.save(city);
                });
    }
}
