package com.carejourney.config;

import com.carejourney.entity.*;
import com.carejourney.repository.*;
import com.carejourney.service.CountryRegionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Idempotently seeds initial cities, all 32 categorized treatments, facilities,
 * 6 sample hospitals (with ranges, sample flags, and transplant price-on-request rows),
 * city tours, stays, placeholder home-country costs, fallback exchange rates,
 * and the initial admin user.
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final CityRepository cityRepository;
    private final TreatmentRepository treatmentRepository;
    private final FacilityRepository facilityRepository;
    private final HospitalRepository hospitalRepository;
    private final HospitalTreatmentRepository hospitalTreatmentRepository;
    private final StayRepository stayRepository;
    private final CityTourRepository cityTourRepository;
    private final HomeCostRepository homeCostRepository;
    private final ExchangeRateRepository exchangeRateRepository;
    private final AdminUserRepository adminUserRepository;
    private final SiteSettingRepository siteSettingRepository;
    private final SupportedCountryRepository supportedCountryRepository;
    private final ExploreDestinationRepository exploreDestinationRepository;
    private final CountryRegionMapper countryRegionMapper;
    private final PasswordEncoder passwordEncoder;
    private final DemoHospitalSeeder demoHospitalSeeder;

    @Value("${carejourney.admin.email:}")
    private String adminEmail;

    @Value("${carejourney.admin.password:}")
    private String adminPassword;

    public DataInitializer(
            CityRepository cityRepository,
            TreatmentRepository treatmentRepository,
            FacilityRepository facilityRepository,
            HospitalRepository hospitalRepository,
            HospitalTreatmentRepository hospitalTreatmentRepository,
            StayRepository stayRepository,
            CityTourRepository cityTourRepository,
            HomeCostRepository homeCostRepository,
            ExchangeRateRepository exchangeRateRepository,
            AdminUserRepository adminUserRepository,
            SiteSettingRepository siteSettingRepository,
            SupportedCountryRepository supportedCountryRepository,
            ExploreDestinationRepository exploreDestinationRepository,
            CountryRegionMapper countryRegionMapper,
            PasswordEncoder passwordEncoder,
            DemoHospitalSeeder demoHospitalSeeder) {
        this.cityRepository = cityRepository;
        this.treatmentRepository = treatmentRepository;
        this.facilityRepository = facilityRepository;
        this.hospitalRepository = hospitalRepository;
        this.hospitalTreatmentRepository = hospitalTreatmentRepository;
        this.stayRepository = stayRepository;
        this.cityTourRepository = cityTourRepository;
        this.homeCostRepository = homeCostRepository;
        this.exchangeRateRepository = exchangeRateRepository;
        this.adminUserRepository = adminUserRepository;
        this.siteSettingRepository = siteSettingRepository;
        this.supportedCountryRepository = supportedCountryRepository;
        this.exploreDestinationRepository = exploreDestinationRepository;
        this.countryRegionMapper = countryRegionMapper;
        this.passwordEncoder = passwordEncoder;
        this.demoHospitalSeeder = demoHospitalSeeder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        seedAdminUser();
        seedSiteSettings();
        seedExchangeRates();
        seedSupportedCountries();

        if (cityRepository.count() == 0) {
            seedInitialCitiesHospitalsAndTours();
        }

        // Idempotent seeder for all 32 treatments across 11 categories
        seedAllCategorizedTreatmentsAndSamplePrices();

        // Idempotent seeder for verified Explore India destinations
        seedExploreDestinations();

        // Idempotent seeder for 25 Phase 15 competition demo hospitals across 5 cities
        demoHospitalSeeder.seedDemoHospitals();
    }

    private void seedInitialCitiesHospitalsAndTours() {
        City delhi = saveCity("Delhi", "delhi");
        City lucknow = saveCity("Lucknow", "lucknow");
        City chennai = saveCity("Chennai", "chennai");
        City mumbai = saveCity("Mumbai", "mumbai");
        City bangalore = saveCity("Bangalore", "bangalore");
        City varanasi = saveCity("Varanasi", "varanasi");

        Treatment knee = ensureTreatment("Knee replacement", "knee-replacement", "Prothèse du genou", "استبدال مفصل الركبة", TreatmentCategory.ORTHOPEDIC);
        Treatment heart = ensureTreatment("Heart bypass (CABG)", "heart-bypass", "Pontage coronarien (CABG)", "جراحة مجازة القلب (CABG)", TreatmentCategory.CARDIAC);
        Treatment ivf = ensureTreatment("IVF cycle", "ivf-cycle", "Cycle de FIV", "دورة أطفال الأنابيب (IVF)", TreatmentCategory.FERTILITY);
        Treatment dental = ensureTreatment("Dental implants", "dental-implant", "Implants dentaires", "زراعة الأسنان", TreatmentCategory.DENTAL);

        Facility halal = saveFacility("halal_food", "Halal Food", "Cuisine Halal", "طعام حلال");
        Facility prayer = saveFacility("prayer_room", "Prayer Room", "Salle de prière", "غرفة صلاة");
        Facility interpreters = saveFacility("interpreters", "Medical Interpreters", "Interprètes médicaux", "مترجمون طبيون");
        Facility pickup = saveFacility("airport_pickup", "Airport Pickup", "Transfert aéroport", "استقبال من المطار");
        Facility femaleDocs = saveFacility("female_doctors", "Female Doctors", "Femmes médecins", "طبيبات متاحات");
        Facility vegMenu = saveFacility("vegetarian_menu", "Vegetarian Menu", "Menu végétarien", "قائمة نباتية");
        Facility wheelchair = saveFacility("wheelchair_access", "Wheelchair Access", "Accès fauteuil roulant", "مجهز للكراسي المتحركة");

        Hospital delhi1 = createSampleHospital(
                "Indraprastha Care Institute (Sample)", "indraprastha-care-institute-sample", delhi,
                "Sarita Vihar, Mathura Road, New Delhi 110076",
                "https://maps.google.com/?q=Sarita+Vihar+New+Delhi",
                1996,
                "Sample quaternary care center in South Delhi featuring robotic joint replacement suites, dedicated cardiac ICUs, and a multilingual international patient lounge.",
                true, true, new BigDecimal("4.80"), 710,
                "Amina Rahman", "intl-delhi1@example.carejourney.in", "+919800000101", new BigDecimal("24.50"),
                Set.of(halal, prayer, interpreters, pickup, femaleDocs, vegMenu, wheelchair),
                List.of("English", "Arabic", "French"),
                "/images/hospitals/hospital-1.svg"
        );
        addTreatments(delhi1, knee, 440000, 495000, 6, 18, heart, 540000, 610000, 9, 25, ivf, 210000, null, 2, 12, dental, 58000, null, 1, 4);
        addDoctor(delhi1, "Dr. Arvind Kulkarni (Sample)", "Orthopedic & Joint Replacement", "MS (Ortho), FRCS", 22);
        addDoctor(delhi1, "Dr. Farah Qureshi (Sample)", "Reproductive Medicine & IVF", "MD (OBG), Fellowship IVF", 16);
        delhi1 = hospitalRepository.save(delhi1);

        Hospital delhi2 = createSampleHospital(
                "Capital Heart & Ortho Center (Sample)", "capital-heart-ortho-center-sample", delhi,
                "Pusa Road, Karol Bagh, New Delhi 110005",
                "https://maps.google.com/?q=Pusa+Road+New+Delhi",
                2008,
                "Sample value-focused specialty hospital in Central Delhi offering transparent fixed-package orthopedic, cardiac, IVF, and dental procedures.",
                false, true, new BigDecimal("4.30"), 260,
                "Vikram Mehta", "intl-delhi2@example.carejourney.in", "+919800000102", new BigDecimal("18.00"),
                Set.of(interpreters, pickup, vegMenu, wheelchair),
                List.of("English", "French"),
                "/images/hospitals/hospital-2.svg"
        );
        addTreatments(delhi2, knee, 295000, 330000, 5, 16, heart, 360000, null, 8, 22, ivf, 145000, null, 2, 10, dental, 34000, null, 1, 3);
        addDoctor(delhi2, "Dr. Rajeshwar Nair (Sample)", "Cardiothoracic Surgery", "MCh (CTVS), FIACS", 19);
        addDoctor(delhi2, "Dr. Sneha Kapoor (Sample)", "Prosthodontics & Implantology", "MDS, FICOI", 12);
        delhi2 = hospitalRepository.save(delhi2);

        Hospital lucknowHosp = createSampleHospital(
                "Awadh Multispeciality Hospital (Sample)", "awadh-multispeciality-hospital-sample", lucknow,
                "Gomti Nagar, Vibhuti Khand, Lucknow 226010",
                "https://maps.google.com/?q=Gomti+Nagar+Lucknow",
                2012,
                "Sample NABH-accredited tertiary hospital in Gomti Nagar with spacious recovery suites, halal kitchen services, and peaceful access to Lucknow heritage sites.",
                false, true, new BigDecimal("4.60"), 380,
                "Zoya Siddiqui", "intl-lucknow@example.carejourney.in", "+919800000103", new BigDecimal("22.00"),
                Set.of(halal, prayer, interpreters, pickup, femaleDocs, wheelchair),
                List.of("English", "Arabic"),
                "/images/hospitals/hospital-3.svg"
        );
        addTreatments(lucknowHosp, knee, 310000, null, 5, 15, heart, 375000, null, 8, 24, ivf, 150000, null, 2, 12, dental, 36000, null, 1, 3);
        addDoctor(lucknowHosp, "Dr. Imran Ansari (Sample)", "Cardiac Bypass Surgery", "MCh (Cardiothoracic)", 17);
        addDoctor(lucknowHosp, "Dr. Priya Verma (Sample)", "Fertility & Gynecology", "MD, DNB (OBG)", 14);
        lucknowHosp = hospitalRepository.save(lucknowHosp);

        Hospital chennaiHosp = createSampleHospital(
                "Coromandel MedCity Chennai (Sample)", "coromandel-medcity-chennai-sample", chennai,
                "Greams Lane, Thousand Lights, Chennai 600006",
                "https://maps.google.com/?q=Thousand+Lights+Chennai",
                1991,
                "Sample JCI-accredited medical hub in Chennai recognized internationally for complex cardiac bypass, joint reconstruction, and fertility care.",
                true, true, new BigDecimal("4.90"), 650,
                "Karthik Subramanian", "intl-chennai@example.carejourney.in", "+919800000104", new BigDecimal("16.50"),
                Set.of(halal, prayer, interpreters, pickup, femaleDocs, vegMenu, wheelchair),
                List.of("English", "Arabic", "French"),
                "/images/hospitals/hospital-4.svg"
        );
        addTreatments(chennaiHosp, knee, 415000, 470000, 6, 18, heart, 495000, 560000, 9, 25, ivf, 195000, null, 2, 12, dental, 52000, null, 1, 4);
        addDoctor(chennaiHosp, "Dr. Sundar Raman (Sample)", "Robotic Knee Replacement", "MS (Ortho), FACS", 24);
        addDoctor(chennaiHosp, "Dr. Meenakshi Iyer (Sample)", "Cardiac Surgery", "MCh (CTVS)", 18);
        chennaiHosp = hospitalRepository.save(chennaiHosp);

        Hospital mumbaiHosp = createSampleHospital(
                "Sahyadri Coastal Hospital (Sample)", "sahyadri-coastal-hospital-sample", mumbai,
                "Bandra Reclamation, Bandra West, Mumbai 400050",
                "https://maps.google.com/?q=Bandra+West+Mumbai",
                2005,
                "Sample NABH-accredited coastal hospital in Mumbai offering French and Arabic medical coordinators, reproductive medicine, and minimally invasive cardiac surgery.",
                false, true, new BigDecimal("4.70"), 420,
                "Nadia Mansoor", "intl-mumbai@example.carejourney.in", "+919800000105", new BigDecimal("11.00"),
                Set.of(halal, prayer, interpreters, pickup, femaleDocs, wheelchair),
                List.of("English", "Arabic", "French"),
                "/images/hospitals/hospital-5.svg"
        );
        addTreatments(mumbaiHosp, knee, 390000, null, 6, 17, heart, 470000, null, 8, 24, ivf, 185000, null, 2, 12, dental, 48000, null, 1, 4);
        addDoctor(mumbaiHosp, "Dr. Salma Merchant (Sample)", "IVF & Reproductive Health", "MD (OBG), MRCOG", 15);
        addDoctor(mumbaiHosp, "Dr. Darius Patel (Sample)", "Implant Dentistry", "MDS, Diplomate ICOI", 20);
        mumbaiHosp = hospitalRepository.save(mumbaiHosp);

        Hospital bangaloreHosp = createSampleHospital(
                "Garden City Medical Center (Sample)", "garden-city-medical-center-sample", bangalore,
                "Bannerghatta Road, Bilekahalli, Bangalore 560076",
                "https://maps.google.com/?q=Bannerghatta+Road+Bangalore",
                2014,
                "Sample value-oriented hospital in Bangalore surrounded by mild year-round weather, ideal for post-operative rehabilitation and gentle nature recovery.",
                false, true, new BigDecimal("4.40"), 310,
                "Rohan Deshmukh", "intl-bangalore@example.carejourney.in", "+919800000106", new BigDecimal("42.00"),
                Set.of(interpreters, pickup, femaleDocs, vegMenu, wheelchair),
                List.of("English", "Arabic"),
                "/images/hospitals/hospital-6.svg"
        );
        addTreatments(bangaloreHosp, knee, 305000, null, 5, 16, heart, 355000, null, 8, 22, ivf, 142000, null, 2, 10, dental, 33000, null, 1, 3);
        addDoctor(bangaloreHosp, "Dr. Kavitha Rao (Sample)", "Joint Reconstruction", "MS (Ortho)", 13);
        addDoctor(bangaloreHosp, "Dr. Vivek Hegde (Sample)", "Cardiothoracic Care", "MCh (CTVS)", 16);
        bangaloreHosp = hospitalRepository.save(bangaloreHosp);

        saveStay(delhi, delhi1, "Surya Recovery Suites South Delhi (Sample)", StayType.SERVICED_APARTMENT, 4800, "1.20");
        saveStay(delhi, delhi2, "Pusa Park Inn Hotel (Sample)", StayType.HOTEL, 3900, "0.80");
        saveStay(lucknow, lucknowHosp, "Gomti Riverfront Residences (Sample)", StayType.SERVICED_APARTMENT, 3400, "1.50");
        saveStay(chennai, chennaiHosp, "Nungambakkam Care Hotel (Sample)", StayType.HOTEL, 4500, "1.00");
        saveStay(mumbai, mumbaiHosp, "Bandra Sea-Breeze Apartments (Sample)", StayType.SERVICED_APARTMENT, 6200, "0.90");
        saveStay(bangalore, bangaloreHosp, "Bannerghatta Garden Stay (Sample)", StayType.HOTEL, 3600, "1.40");

        saveTour(delhi, "Red Fort Heritage Drive & Guided Visit", TourType.IN_CITY, RecoveryLevel.MODERATE, 3500);
        saveTour(delhi, "India Gate Evening Stroll & Gardens", TourType.IN_CITY, RecoveryLevel.LIGHT, 2200);
        saveTour(delhi, "Agra (Taj Mahal) Day Excursion", TourType.OUT_OF_CITY, RecoveryLevel.MODERATE, 9500);
        saveTour(delhi, "Jaipur Pink City Multi-Day Companion Tour", TourType.OUT_OF_CITY, RecoveryLevel.ACTIVE, 18500);

        saveTour(lucknow, "Bara Imambara Gentle Heritage Tour", TourType.IN_CITY, RecoveryLevel.LIGHT, 2500);
        saveTour(lucknow, "Rumi Darwaza & Old City Drive", TourType.IN_CITY, RecoveryLevel.LIGHT, 2000);
        saveTour(lucknow, "Ayodhya Cultural Day Trip", TourType.OUT_OF_CITY, RecoveryLevel.MODERATE, 7500);
        saveTour(lucknow, "Varanasi Riverfront Multi-Day Companion Tour", TourType.OUT_OF_CITY, RecoveryLevel.ACTIVE, 16500);

        saveTour(chennai, "Marina Beach Sunrise Drive & Promenade", TourType.IN_CITY, RecoveryLevel.LIGHT, 2100);
        saveTour(chennai, "Mahabalipuram Coastal Sculptures Day Trip", TourType.OUT_OF_CITY, RecoveryLevel.MODERATE, 6800);
        saveTour(chennai, "Pondicherry French Quarter Multi-Day Tour", TourType.OUT_OF_CITY, RecoveryLevel.ACTIVE, 15500);

        saveTour(mumbai, "Gateway of India & Marine Drive Tour", TourType.IN_CITY, RecoveryLevel.LIGHT, 2800);
        saveTour(mumbai, "Lonavala Hill Retreat Day Trip", TourType.OUT_OF_CITY, RecoveryLevel.MODERATE, 8200);
        saveTour(mumbai, "Goa Coastal Recovery & Companion Escape", TourType.OUT_OF_CITY, RecoveryLevel.ACTIVE, 22000);

        saveTour(bangalore, "Lalbagh Botanical Garden Recovery Walk", TourType.IN_CITY, RecoveryLevel.LIGHT, 1900);
        saveTour(bangalore, "Bangalore Palace & Heritage Grounds", TourType.IN_CITY, RecoveryLevel.LIGHT, 2600);
        saveTour(bangalore, "Mysore Royal Palace Day Excursion", TourType.OUT_OF_CITY, RecoveryLevel.MODERATE, 8900);
        saveTour(bangalore, "Coorg Coffee Hills Multi-Day Companion Tour", TourType.OUT_OF_CITY, RecoveryLevel.ACTIVE, 19500);
    }

    private void seedAllCategorizedTreatmentsAndSamplePrices() {
        // Transplants
        Treatment liver = ensureTreatment("Liver transplant", "liver-transplant", "Greffe du foie", "زراعة الكبد", TreatmentCategory.TRANSPLANTS);
        Treatment kidney = ensureTreatment("Kidney transplant", "kidney-transplant", "Greffe du rein", "زراعة الكلى", TreatmentCategory.TRANSPLANTS);
        Treatment heartTx = ensureTreatment("Heart transplant", "heart-transplant", "Greffe cardiaque", "زراعة القلب", TreatmentCategory.TRANSPLANTS);
        Treatment bmt = ensureTreatment("Bone marrow / stem cell transplant", "bone-marrow-transplant", "Greffe de moelle osseuse / cellules souches", "زراعة نخاع العظم والخلايا الجذعية", TreatmentCategory.TRANSPLANTS);
        Treatment cornea = ensureTreatment("Cornea transplant", "cornea-transplant", "Greffe de cornée", "زراعة القرنية", TreatmentCategory.TRANSPLANTS);

        // Cardiac
        Treatment cabg = ensureTreatment("Heart bypass (CABG)", "heart-bypass", "Pontage coronarien (CABG)", "جراحة مجازة القلب (CABG)", TreatmentCategory.CARDIAC);
        Treatment valve = ensureTreatment("Heart valve replacement", "heart-valve-replacement", "Remplacement valvulaire cardiaque", "استبدال صمام القلب", TreatmentCategory.CARDIAC);
        Treatment angio = ensureTreatment("Angioplasty with stent", "angioplasty-stent", "Angioplastie avec stent", "قسطرة الشرايين وتركيب دعامة", TreatmentCategory.CARDIAC);
        Treatment pacemaker = ensureTreatment("Pacemaker implantation", "pacemaker-implantation", "Implantation de stimulateur cardiaque", "زراعة منظم ضربات القلب", TreatmentCategory.CARDIAC);

        // Orthopedic
        Treatment knee = ensureTreatment("Knee replacement", "knee-replacement", "Prothèse du genou", "استبدال مفصل الركبة", TreatmentCategory.ORTHOPEDIC);
        Treatment hip = ensureTreatment("Hip replacement", "hip-replacement", "Prothèse de la hanche", "استبدال مفصل الورك", TreatmentCategory.ORTHOPEDIC);
        Treatment spine = ensureTreatment("Spine surgery", "spine-surgery", "Chirurgie de la colonne vertébrale", "جراحة العمود الفقري", TreatmentCategory.ORTHOPEDIC);
        Treatment acl = ensureTreatment("Shoulder / ACL arthroscopy", "shoulder-acl-arthroscopy", "Arthroscopie épaule / LCA", "منظار الكتف أو الرباط الصليبي", TreatmentCategory.ORTHOPEDIC);

        // Oncology
        Treatment cancerSurg = ensureTreatment("Cancer surgery", "cancer-surgery", "Chirurgie oncologique", "جراحة الأورام", TreatmentCategory.ONCOLOGY);
        Treatment chemo = ensureTreatment("Chemotherapy", "chemotherapy", "Chimiothérapie", "العلاج الكيميائي", TreatmentCategory.ONCOLOGY);
        Treatment radiation = ensureTreatment("Radiation therapy", "radiation-therapy", "Radiothérapie", "العلاج الإشعاعي", TreatmentCategory.ONCOLOGY);
        Treatment roboticCancer = ensureTreatment("Robotic cancer surgery", "robotic-cancer-surgery", "Chirurgie robotique du cancer", "جراحة الأورام بالروبوت", TreatmentCategory.ONCOLOGY);

        // Neurology and others
        Treatment brain = ensureTreatment("Brain tumour surgery", "brain-tumour-surgery", "Chirurgie des tumeurs cérébrales", "جراحة أورام الدماغ", TreatmentCategory.NEUROLOGY);
        Treatment dbs = ensureTreatment("Deep brain stimulation", "deep-brain-stimulation", "Stimulation cérébrale profonde", "التحفيز العميق للدماغ", TreatmentCategory.NEUROLOGY);

        // Fertility
        Treatment ivf = ensureTreatment("IVF cycle", "ivf-cycle", "Cycle de FIV", "دورة أطفال الأنابيب (IVF)", TreatmentCategory.FERTILITY);
        Treatment iui = ensureTreatment("IUI", "iui", "Insémination intra-utérine (IIU)", "التلقيح الصناعي داخل الرحم (IUI)", TreatmentCategory.FERTILITY);

        // Eye
        Treatment cataract = ensureTreatment("Cataract surgery", "cataract-surgery", "Chirurgie de la cataracte", "جراحة المياه البيضاء (الساد)", TreatmentCategory.EYE);
        Treatment lasik = ensureTreatment("LASIK", "lasik", "Chirurgie LASIK", "تصحيح النظر بالليزك (LASIK)", TreatmentCategory.EYE);

        // Dental
        Treatment dental = ensureTreatment("Dental implants", "dental-implant", "Implants dentaires", "زراعة الأسنان", TreatmentCategory.DENTAL);
        Treatment smile = ensureTreatment("Full smile makeover", "full-smile-makeover", "Réhabilitation complète du sourire", "تجميل وتقويم الابتسامة الكاملة", TreatmentCategory.DENTAL);

        // Cosmetic
        Treatment hair = ensureTreatment("Hair transplant", "hair-transplant", "Greffe de cheveux", "زراعة الشعر", TreatmentCategory.COSMETIC);
        Treatment rhino = ensureTreatment("Rhinoplasty", "rhinoplasty", "Rhinoplastie", "تجميل الأنف", TreatmentCategory.COSMETIC);
        Treatment breast = ensureTreatment("Breast reconstruction", "breast-reconstruction", "Reconstruction mammaire", "ترميم الثدي", TreatmentCategory.COSMETIC);

        // Bariatric and general
        Treatment bariatric = ensureTreatment("Bariatric (weight-loss) surgery", "bariatric-surgery", "Chirurgie bariatrique", "جراحة السمنة وإنقاص الوزن", TreatmentCategory.BARIATRIC_GENERAL);
        Treatment hernia = ensureTreatment("Hernia repair", "hernia-repair", "Cure de hernie", "إصلاح الفتق", TreatmentCategory.BARIATRIC_GENERAL);

        // Wellness
        Treatment ayurveda = ensureTreatment("Ayurveda Panchakarma", "ayurveda-panchakarma", "Ayurveda Panchakarma", "علاج الأيورفيدا بانشاكارما", TreatmentCategory.WELLNESS);
        Treatment checkup = ensureTreatment("Full-body health check-up", "full-body-checkup", "Bilan de santé complet", "الفحص الطبي الشامل للجسم", TreatmentCategory.WELLNESS);

        // Seed sample transplant (priceOnRequest=true) & selected new sample hospital treatments idempotently
        hospitalRepository.findBySlug("indraprastha-care-institute-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, liver, null, null, true, 14, 45, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, kidney, null, null, true, 10, 30, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, heartTx, null, null, true, 21, 60, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, bmt, null, null, true, 25, 60, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, cornea, null, null, true, 2, 10, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, hip, 380000, 445000, false, 6, 18, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, spine, 340000, 430000, false, 5, 20, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, bariatric, 290000, 360000, false, 4, 14, "SAMPLE placeholder quote (legacy review)", true);
        });

        hospitalRepository.findBySlug("coromandel-medcity-chennai-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, liver, null, null, true, 14, 45, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, kidney, null, null, true, 10, 30, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, heartTx, null, null, true, 21, 60, "SAMPLE — subject to authorization committee", false);
            ensureSampleHospitalPrice(h, valve, 410000, 490000, false, 8, 24, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, roboticCancer, 480000, 590000, false, 7, 21, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, brain, 420000, 520000, false, 8, 25, "SAMPLE placeholder quote", false);
        });

        hospitalRepository.findBySlug("capital-heart-ortho-center-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, angio, 165000, 210000, false, 2, 7, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, pacemaker, 220000, 295000, false, 3, 10, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, hip, 285000, 340000, false, 5, 16, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, acl, 145000, 185000, false, 2, 14, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, hernia, 95000, 125000, false, 2, 7, "SAMPLE placeholder quote", true);
        });

        hospitalRepository.findBySlug("sahyadri-coastal-hospital-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, cancerSurg, 260000, 390000, false, 6, 21, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, chemo, 65000, 120000, false, 1, 7, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, radiation, 190000, 270000, false, 1, 21, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, dbs, 680000, 790000, false, 6, 21, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, iui, 42000, 58000, false, 1, 3, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, smile, 180000, 260000, false, 2, 5, "SAMPLE placeholder quote", false);
        });

        hospitalRepository.findBySlug("awadh-multispeciality-hospital-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, cataract, 45000, 72000, false, 1, 5, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, lasik, 55000, 85000, false, 1, 3, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, hair, 85000, 140000, false, 1, 7, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, rhino, 125000, 185000, false, 2, 10, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, breast, 210000, 290000, false, 4, 14, "SAMPLE placeholder quote", false);
        });

        hospitalRepository.findBySlug("garden-city-medical-center-sample").ifPresent(h -> {
            ensureSampleHospitalPrice(h, ayurveda, 65000, 115000, false, 7, 14, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, checkup, 18000, 35000, false, 1, 1, "SAMPLE placeholder quote", false);
            ensureSampleHospitalPrice(h, spine, 275000, 350000, false, 5, 18, "SAMPLE placeholder quote", false);
        });

        // Seed placeholder HomeCosts (flagged sampleData = true). Intentionally omit Transplants & Wellness
        // for West/ME/Africa so treatments without home-country costs hide comparison there,
        // while seeding placeholder SOUTH_ASIA costs for every treatment (editable & flagged SAMPLE).
        ensureHomeCosts(knee, 42000, 18500, 11500, 7200);
        ensureHomeCosts(cabg, 95000, 32000, 19500, 9500);
        ensureHomeCosts(ivf, 16500, 7500, 5200, 3900);
        ensureHomeCosts(dental, 4500, 2200, 1450, 1100);
        ensureHomeCosts(hip, 40000, 17000, 10500, 6800);
        ensureHomeCosts(spine, 48000, 19000, 12000, 7500);
        ensureHomeCosts(valve, 88000, 29000, 18000, 9200);
        ensureHomeCosts(angio, 28000, 11000, 7200, 3800);
        ensureHomeCosts(pacemaker, 32000, 13000, 8500, 4400);
        ensureHomeCosts(acl, 21000, 8500, 5800, 3200);
        ensureHomeCosts(cancerSurg, 55000, 21000, 14000, 6500);
        ensureHomeCosts(roboticCancer, 68000, 26000, 17500, 9000);
        ensureHomeCosts(brain, 72000, 27000, 16500, 8800);
        ensureHomeCosts(dbs, 85000, 35000, 22000, 12500);
        ensureHomeCosts(bariatric, 24000, 11500, 7800, 5400);
        ensureHomeCosts(hernia, 11000, 5200, 3400, 2100);
        ensureHomeCosts(cataract, 4800, 2400, 1600, 1050);
        ensureHomeCosts(lasik, 4200, 2100, 1500, 1150);
        ensureHomeCosts(hair, 12000, 5500, 3800, 2300);
        ensureHomeCosts(rhino, 9500, 4800, 3200, 2400);
        ensureHomeCosts(breast, 18000, 8500, 5800, 4200);
        ensureHomeCosts(smile, 16000, 7200, 4500, 3100);
        ensureHomeCosts(iui, 3800, 1800, 1200, 850);
        saveHomeCostIfMissing(liver, Region.SOUTH_ASIA, 36000);
        saveHomeCostIfMissing(kidney, Region.SOUTH_ASIA, 18000);
        saveHomeCostIfMissing(heartTx, Region.SOUTH_ASIA, 48000);
        saveHomeCostIfMissing(bmt, Region.SOUTH_ASIA, 32000);
        saveHomeCostIfMissing(cornea, Region.SOUTH_ASIA, 4500);
        saveHomeCostIfMissing(chemo, Region.SOUTH_ASIA, 2200);
        saveHomeCostIfMissing(radiation, Region.SOUTH_ASIA, 4600);
        saveHomeCostIfMissing(ayurveda, Region.SOUTH_ASIA, 1600);
        saveHomeCostIfMissing(checkup, Region.SOUTH_ASIA, 550);
    }

    private Treatment ensureTreatment(String name, String slug, String nameFr, String nameAr, TreatmentCategory category) {
        return treatmentRepository.findBySlug(slug)
                .map(existing -> {
                    boolean changed = false;
                    if (existing.getCategory() != category) {
                        existing.setCategory(category);
                        changed = true;
                    }
                    if (!existing.getName().equals(name)) {
                        existing.setName(name);
                        existing.setNameFr(nameFr);
                        existing.setNameAr(nameAr);
                        changed = true;
                    }
                    return changed ? treatmentRepository.save(existing) : existing;
                })
                .orElseGet(() -> {
                    Treatment t = new Treatment();
                    t.setName(name);
                    t.setSlug(slug);
                    t.setNameFr(nameFr);
                    t.setNameAr(nameAr);
                    t.setCategory(category);
                    return treatmentRepository.save(t);
                });
    }

    private void ensureSampleHospitalPrice(
            Hospital hospital, Treatment treatment,
            Integer minInr, Integer maxInr, boolean priceOnRequest,
            int stayDays, int recoveryDays, String sourceNote, boolean markStale) {
        if (hospitalTreatmentRepository.findByHospitalIdAndTreatmentId(hospital.getId(), treatment.getId()).isPresent()) {
            return;
        }
        HospitalTreatment ht = new HospitalTreatment();
        ht.setHospital(hospital);
        ht.setTreatment(treatment);
        ht.setPriceInr(minInr);
        ht.setPriceMaxInr(maxInr);
        ht.setPriceOnRequest(priceOnRequest);
        ht.setStayDays(stayDays);
        ht.setRecoveryDays(recoveryDays);
        ht.setSourceNote(sourceNote);
        ht.setSamplePrice(true);
        ht.setLastUpdatedAt(markStale ? LocalDateTime.now().minusDays(120) : LocalDateTime.now());
        hospitalTreatmentRepository.save(ht);
    }

    private void ensureHomeCosts(Treatment t, int westUsd, int meUsd, int africaUsd, int southAsiaUsd) {
        saveHomeCostIfMissing(t, Region.WEST, westUsd);
        saveHomeCostIfMissing(t, Region.MIDDLE_EAST, meUsd);
        saveHomeCostIfMissing(t, Region.AFRICA, africaUsd);
        saveHomeCostIfMissing(t, Region.SOUTH_ASIA, southAsiaUsd);
    }

    private void seedSupportedCountries() {
        for (String iso : java.util.Locale.getISOCountries()) {
            if (!supportedCountryRepository.existsById(iso)) {
                SupportedCountry sc = new SupportedCountry();
                sc.setCode(iso);
                String enName = countryRegionMapper.getDisplayCountry(iso, java.util.Locale.ENGLISH);
                sc.setName(enName != null && !enName.isBlank() ? enName : iso);
                sc.setRegion(countryRegionMapper.suggestDefaultRegion(iso));
                sc.setEnabled(true);
                supportedCountryRepository.save(sc);
            }
        }
    }

    private void saveHomeCostIfMissing(Treatment t, Region region, int costUsd) {
        if (homeCostRepository.findByTreatmentIdAndRegion(t.getId(), region).isPresent()) {
            return;
        }
        HomeCost hc = new HomeCost();
        hc.setTreatment(t);
        hc.setRegion(region);
        hc.setCostUsd(costUsd);
        hc.setSampleData(true);
        homeCostRepository.save(hc);
    }

    private void seedAdminUser() {
        if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            log.warn("Skipping initial admin user seeding because ADMIN_EMAIL or ADMIN_PASSWORD is not configured.");
            return;
        }
        String normalizedEmail = adminEmail.trim();
        if (adminUserRepository.findByEmailIgnoreCase(normalizedEmail).isEmpty()) {
            AdminUser admin = new AdminUser();
            admin.setEmail(normalizedEmail);
            admin.setPasswordHash(passwordEncoder.encode(adminPassword));
            admin.setRole("ROLE_ADMIN");
            adminUserRepository.save(admin);
        }
    }

    private void seedSiteSettings() {
        if (!siteSettingRepository.existsById(1L)) {
            SiteSetting setting = new SiteSetting();
            setting.setId(1L);
            siteSettingRepository.save(setting);
        }
    }

    private void seedExchangeRates() {
        if (exchangeRateRepository.count() > 0) {
            return;
        }
        Map<String, String> fallback = Map.of(
                "INR", "1.00000000",
                "USD", "0.01190000",
                "EUR", "0.01100000",
                "GBP", "0.00940000",
                "AED", "0.04370000",
                "SAR", "0.04460000",
                "NGN", "19.20000000",
                "KES", "1.54000000",
                "ZAR", "0.21500000"
        );
        LocalDateTime now = LocalDateTime.now();
        fallback.forEach((code, rate) -> {
            ExchangeRate er = new ExchangeRate();
            er.setCurrency(code);
            er.setRatePerInr(new BigDecimal(rate));
            er.setUpdatedAt(now);
            exchangeRateRepository.save(er);
        });
    }

    private City saveCity(String name, String slug) {
        City city = new City();
        city.setName(name);
        city.setSlug(slug);
        city.setCountry("India");
        city.setActive(true);
        return cityRepository.save(city);
    }

    private Facility saveFacility(String key, String en, String fr, String ar) {
        Facility f = new Facility();
        f.setKey(key);
        f.setLabelEn(en);
        f.setLabelFr(fr);
        f.setLabelAr(ar);
        return facilityRepository.save(f);
    }

    private Hospital createSampleHospital(
            String name, String slug, City city, String address, String mapUrl,
            int establishedYear, String description, boolean jci, boolean nabh,
            BigDecimal rating, int beds, String deskName, String deskEmail,
            String deskWhatsapp, BigDecimal airportKm, Set<Facility> facilities,
            List<String> languages, String photoPath) {
        Hospital h = new Hospital();
        h.setName(name);
        h.setSlug(slug);
        h.setCity(city);
        h.setAddress(address);
        h.setMapUrl(mapUrl);
        h.setEstablishedYear(establishedYear);
        h.setDescription(description);
        h.setJciAccredited(jci);
        h.setNabhAccredited(nabh);
        h.setRating(rating);
        h.setBeds(beds);
        h.setStatus(HospitalStatus.PUBLISHED);
        h.setDeskContactName(deskName);
        h.setDeskEmail(deskEmail);
        h.setDeskWhatsapp(deskWhatsapp);
        h.setAirportDistanceKm(airportKm);
        h.setSampleData(true);
        h.setDataSource(Hospital.SOURCE_SAMPLE);
        h.setMetricsVerified(Boolean.TRUE);
        h.getFacilities().addAll(facilities);

        for (String lang : languages) {
            HospitalLanguage hl = new HospitalLanguage();
            hl.setHospital(h);
            hl.setLanguage(lang);
            h.getLanguages().add(hl);
        }

        HospitalPhoto photo = new HospitalPhoto();
        photo.setHospital(h);
        photo.setPath(photoPath);
        photo.setSortOrder(0);
        photo.setCover(true);
        h.getPhotos().add(photo);

        return h;
    }

    private void addTreatments(
            Hospital h,
            Treatment t1, Integer p1, Integer max1, int s1, int r1,
            Treatment t2, Integer p2, Integer max2, int s2, int r2,
            Treatment t3, Integer p3, Integer max3, int s3, int r3,
            Treatment t4, Integer p4, Integer max4, int s4, int r4) {
        addOneTreatment(h, t1, p1, max1, s1, r1);
        addOneTreatment(h, t2, p2, max2, s2, r2);
        addOneTreatment(h, t3, p3, max3, s3, r3);
        addOneTreatment(h, t4, p4, max4, s4, r4);
    }

    private void addOneTreatment(Hospital h, Treatment t, Integer priceInr, Integer priceMaxInr, int stayDays, int recoveryDays) {
        HospitalTreatment ht = new HospitalTreatment();
        ht.setHospital(h);
        ht.setTreatment(t);
        ht.setPriceInr(priceInr);
        ht.setPriceMaxInr(priceMaxInr);
        ht.setPriceOnRequest(false);
        ht.setSourceNote("SAMPLE placeholder quote");
        ht.setSamplePrice(true);
        ht.setLastUpdatedAt(LocalDateTime.now());
        ht.setStayDays(stayDays);
        ht.setRecoveryDays(recoveryDays);
        h.getTreatments().add(ht);
    }

    private void addDoctor(Hospital h, String name, String specialty, String qual, int exp) {
        Doctor d = new Doctor();
        d.setHospital(h);
        d.setName(name);
        d.setSpecialty(specialty);
        d.setQualification(qual);
        d.setExperienceYears(exp);
        d.setPhotoPath("/images/doctors/doctor-placeholder.svg");
        h.getDoctors().add(d);
    }

    private void saveStay(City city, Hospital hospital, String name, StayType type, int price, String distKm) {
        Stay s = new Stay();
        s.setCity(city);
        s.setHospital(hospital);
        s.setName(name);
        s.setType(type);
        s.setPricePerNightInr(price);
        s.setDistanceKm(new BigDecimal(distKm));
        stayRepository.save(s);
    }

    private void saveTour(City city, String name, TourType type, RecoveryLevel level, int priceInr) {
        CityTour tour = new CityTour();
        tour.setCity(city);
        tour.setName(name);
        tour.setType(type);
        tour.setRecoveryLevel(level);
        tour.setPriceInr(priceInr);
        tour.setCompanionFriendly(true);
        cityTourRepository.save(tour);
    }

    private void seedExploreDestinations() {
        // Delhi & Golden Triangle Nearby
        ensureDestination("india-gate-delhi", "delhi", "delhi", "New Delhi", "New Delhi", "نيودلهي",
                "India Gate", "Porte de l'Inde", "بوابة الهند",
                DestinationCategory.HISTORICAL_MONUMENT,
                "Open civic promenade and war memorial gardens in central New Delhi, suited to calm evening strolls.",
                "Esplanade civique ouverte et jardins mémoriaux au cœur de New Delhi, propices aux promenades douces.",
                "ممشى مفتوح وحدائق تذكارية في وسط نيودلهي مناسب للنزهات المسائية الهادئة.",
                "28.6129120", "77.2295097", "/images/explore/delhi-heritage.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("qutub-minar-delhi", "delhi", "delhi", "New Delhi", "New Delhi", "نيودلهي",
                "Qutub Minar", "Qutub Minar", "قطب منار",
                DestinationCategory.HISTORICAL_MONUMENT,
                "UNESCO World Heritage Indo-Islamic stone minaret surrounded by landscaped archaeological gardens.",
                "Minaret historique classé à l'UNESCO entouré de jardins archéologiques arborés.",
                "مئذنة تاريخية مدرجة ضمن التراث العالمي لليونسكو محاطة بحدائق أثرية منسقة.",
                "28.5244754", "77.1855206", "/images/explore/delhi-heritage.svg", RecoveryLevel.MODERATE, false);

        ensureDestination("red-fort-delhi", "delhi", "delhi", "New Delhi", "New Delhi", "نيودلهي",
                "Red Fort (Lal Qila)", "Fort Rouge (Lal Qila)", "القلعة الحمراء",
                DestinationCategory.HISTORICAL_MONUMENT,
                "Historic 17th-century Mughal sandstone citadel complex with expansive museum pavilions.",
                "Citadelle moghole historique en grès rouge du XVIIe siècle avec musées et pavillons.",
                "قلعة مغولية تاريخية من الحجر الرملي الأحمر تعود للقرن السابع عشر مع متاحف وحدائق.",
                "28.6561592", "77.2410203", "/images/explore/delhi-heritage.svg", RecoveryLevel.MODERATE, false);

        ensureDestination("humayun-lotus-delhi", "delhi", "delhi", "New Delhi", "New Delhi", "نيودلهي",
                "Humayun's Tomb & Lotus Temple", "Tombeau d'Humayun & Temple du Lotus", "ضريح همايون ومعبد اللوتس",
                DestinationCategory.CULTURAL,
                "Serene architectural landmarks and quiet heritage lawns in South Delhi near major hospitals.",
                "Monuments architecturaux paisibles et jardins historiques au sud de Delhi près des grands hôpitaux.",
                "معالم معمارية هادئة وحدائق تراثية في جنوب دلهي بالقرب من المستشفيات الكبرى.",
                "28.5932818", "77.2507488", "/images/explore/delhi-heritage.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("dilli-haat-delhi", "delhi", "delhi", "New Delhi", "New Delhi", "نيودلهي",
                "Dilli Haat Crafts Bazaar", "Bazar artisanal Dilli Haat", "سوق ديلي هات للحرف",
                DestinationCategory.SHOPPING_LOCAL,
                "Open-air regional handicrafts, handloom textiles, and Indian cuisine plaza.",
                "Place piétonne en plein air dédiée à l'artisanat indien, aux textiles et aux spécialités locales.",
                "ساحة مفتوحة للحرف اليدوية والمنسوجات التقليدية والمأكولات الهندية.",
                "28.5731564", "77.2074931", "/images/explore/delhi-heritage.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("taj-mahal-agra", "agra", "delhi,lucknow", "Agra", "Agra", "أغرا",
                "Taj Mahal (Agra)", "Taj Mahal (Agra)", "تاج محل (أغرا)",
                DestinationCategory.NEARBY_EXCURSION,
                "World-renowned ivory-white marble mausoleum on the Yamuna riverbank; popular intercity day excursion.",
                "Célèbre mausolée en marbre blanc au bord de la Yamuna, prisé comme excursion d'une journée.",
                "الضريح الرخامي الأبيض الشهير على ضفاف نهر يامونا، يُعد من أبرز الرحلات النهارية القريبة.",
                "27.1751448", "78.0421422", "/images/explore/taj-agra.svg", RecoveryLevel.MODERATE, true);

        ensureDestination("agra-fort", "agra", "delhi,lucknow", "Agra", "Agra", "أغرا",
                "Agra Fort", "Fort d'Agra", "قلعة أغرا",
                DestinationCategory.NEARBY_EXCURSION,
                "UNESCO-listed red sandstone Mughal fortress overlooking gardens and the Taj Mahal in the distance.",
                "Forteresse moghole classée à l'UNESCO offrant des cours intérieures et une vue sur le Taj Mahal.",
                "قلعة مغولية مدرجة بالتراث العالمي تطل على الحدائق ونهر يامونا.",
                "27.1795328", "78.0211120", "/images/explore/taj-agra.svg", RecoveryLevel.MODERATE, true);

        ensureDestination("hawa-mahal-jaipur", "jaipur", "delhi", "Jaipur", "Jaipur", "جايبور",
                "Hawa Mahal & Pink City", "Hawa Mahal & Ville Rose", "هاوا محل والمدينة الوردية",
                DestinationCategory.NEARBY_EXCURSION,
                "Iconic honeycomb sandstone facade and vibrant traditional jewelry and textile bazaars in Jaipur.",
                "Façade emblématique en grès rose et marchés traditionnels animés au cœur de Jaipur.",
                "الواجهة الرملية الشهيرة والأسواق التقليدية في المدينة الوردية بجايبور.",
                "26.9239363", "75.8267438", "/images/explore/jaipur-palace.svg", RecoveryLevel.MODERATE, true);

        ensureDestination("amber-fort-jaipur", "jaipur", "delhi", "Jaipur", "Jaipur", "جايبور",
                "Amber Fort (Amer)", "Fort d'Amber", "قلعة أمبر",
                DestinationCategory.NEARBY_EXCURSION,
                "Hilltop Rajput palace-fortress overlooking Maota Lake in Rajasthan.",
                "Palais-forteresse rajpoute perché au-dessus du lac Maota au Rajasthan.",
                "قصر وقلعة تاريخية على تلة تطل على بحيرة ماوتا في راجاستان.",
                "26.9854865", "75.8513454", "/images/explore/jaipur-palace.svg", RecoveryLevel.ACTIVE, true);

        // Mumbai
        ensureDestination("gateway-of-india-mumbai", "mumbai", "mumbai", "Mumbai", "Mumbai", "مومباي",
                "Gateway of India", "Porte de l'Inde (Mumbai)", "بوابة الهند (مومباي)",
                DestinationCategory.HISTORICAL_MONUMENT,
                "Iconic waterfront basalt arch monument overlooking Mumbai Harbour with flat pedestrian plaza access.",
                "Monument emblématique face au port de Mumbai avec esplanade piétonne plane.",
                "معلم تاريخي شهير مطل على ميناء مومباي مع ساحة مشي مستوية ومريحة.",
                "18.9219841", "72.8346543", "/images/explore/mumbai-coast.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("marine-drive-mumbai", "mumbai", "mumbai", "Mumbai", "Mumbai", "مومباي",
                "Marine Drive Promenade", "Promenade Marine Drive", "كورنيش مارين درايف",
                DestinationCategory.NATURE_SCENIC,
                "Curving Arabian Sea coastal boulevard ideal for gentle sunset drives and sea breeze recovery walks.",
                "Boulevard côtier face à la mer d'Arabie idéal pour une promenade tranquille au coucher du soleil.",
                "ممشى ساحلي مطل على بحر العرب مثالي لجولات الغروب الهادئة والهواء النقي.",
                "18.9432111", "72.8235321", "/images/explore/mumbai-coast.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("kala-ghoda-mumbai", "mumbai", "mumbai", "Mumbai", "Mumbai", "مومباي",
                "Kala Ghoda & Heritage Art District", "Quartier culturel Kala Ghoda", "حي كالا غودا الثقافي",
                DestinationCategory.CULTURAL,
                "Historic museum precinct featuring colonial-era galleries, quiet cafes, and South Mumbai heritage walks.",
                "Quartier des musées et galeries historiques proposant des visites culturelles calmes.",
                "منطقة متاحف ومعارض تراثية هادئة في جنوب مومباي.",
                "18.9268621", "72.8325411", "/images/explore/mumbai-coast.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("colaba-bazaar-mumbai", "mumbai", "mumbai", "Mumbai", "Mumbai", "مومباي",
                "Colaba Causeway Local Shopping", "Marché local de Colaba Causeway", "سوق كولابا كوزواي المحلي",
                DestinationCategory.SHOPPING_LOCAL,
                "Lively coastal avenue known for textiles, souvenirs, and nearby seafront dining.",
                "Avenue animée réputée pour ses boutiques d'artisanat, textiles et restaurants côtiers.",
                "شارع حيوي للتسوق المحلي وشراء المنسوجات والهدايا التذكارية.",
                "18.9225000", "72.8320000", "/images/explore/mumbai-coast.svg", RecoveryLevel.MODERATE, false);

        // Lucknow & Varanasi
        ensureDestination("bara-imambara-lucknow", "lucknow", "lucknow", "Lucknow", "Lucknow", "لكناو",
                "Bara Imambara & Heritage Courtyard", "Bara Imambara (Lucknow)", "بارا إمامبارا (لكناو)",
                DestinationCategory.HISTORICAL_MONUMENT,
                "18th-century Awadhi architectural monument with expansive shaded courtyards in Old Lucknow.",
                "Monument historique awadhi du XVIIIe siècle doté de vastes cours ombragées.",
                "معلم معماري تاريخي من القرن الثامن عشر بساحات واسعة وظليلة في لكناو.",
                "26.8691000", "80.9129000", "/images/explore/varanasi-ghats.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("hazratganj-lucknow", "lucknow", "lucknow", "Lucknow", "Lucknow", "لكناو",
                "Hazratganj Chikankari Shopping District", "Quartier artisanal de Hazratganj", "سوق حضرة غانج التقليدي",
                DestinationCategory.SHOPPING_LOCAL,
                "Classic tree-lined promenade celebrated for traditional Chikankari embroidery and heritage cafes.",
                "Promenade arborée réputée pour la broderie Chikankari et les cafés traditionnels.",
                "حي تسوق مشجّر يشتهر بتطريز تشيكانكاري التقليدي والمقاهي الهادئة.",
                "26.8467088", "80.9461660", "/images/explore/varanasi-ghats.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("ganga-ghats-varanasi", "varanasi", "varanasi,lucknow", "Varanasi", "Varanasi", "فاراناسي",
                "Ganga Ghats & Evening Aarti (Varanasi)", "Ghats du Gange (Varanasi)", "ضفاف نهر الغانج (فاراناسي)",
                DestinationCategory.CULTURAL,
                "Ancient stone riverfront steps along the Ganges offering sunrise boat viewing and cultural evening rituals.",
                "Quais historiques sur le Gange offrant des promenades matinales en bateau et des cérémonies culturelles.",
                "المدرجات النهرية التاريخية على ضفاف نهر الغانج لجولات القوارب الهادئة والتراث الروحي.",
                "25.3065645", "83.0103786", "/images/explore/varanasi-ghats.svg", RecoveryLevel.MODERATE, true);

        ensureDestination("sarnath-varanasi", "varanasi", "varanasi,lucknow", "Varanasi (Sarnath)", "Varanasi (Sarnath)", "سارناث (فاراناسي)",
                "Sarnath Archaeological Park & Stupa", "Parc archéologique de Sarnath", "حديقة سارناث الأثرية",
                DestinationCategory.CULTURAL,
                "Peaceful Buddhist heritage sanctuary and museum gardens just outside Varanasi.",
                "Sanctuaire bouddhique paisible et jardins archéologiques aux portes de Varanasi.",
                "موقع تراثي بوذي هادئ وحدائق متحف خارج فاراناسي.",
                "25.3762078", "83.0226797", "/images/explore/varanasi-ghats.svg", RecoveryLevel.LIGHT, true);

        // Chennai & Coast
        ensureDestination("marina-beach-chennai", "chennai", "chennai", "Chennai", "Chennai", "تشيناي",
                "Marina Beach Sunrise Promenade", "Promenade de Marina Beach", "شاطئ مارينا",
                DestinationCategory.NATURE_SCENIC,
                "Expansive Bay of Bengal urban seafront with accessible paved walkways along coastal Chennai.",
                "Vaste littoral le long du golfe du Bengale offrant des allées piétonnes accessibles.",
                "ممشى بحري واسع على خليج البنغال بمسارات مستوية ومريحة.",
                "13.0499526", "80.2824026", "/images/explore/south-heritage.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("mylapore-chennai", "chennai", "chennai", "Chennai", "Chennai", "تشيناي",
                "Mylapore Cultural Heritage Quarter", "Quartier culturel de Mylapore", "حي مايلابور الثقافي",
                DestinationCategory.CULTURAL,
                "Traditional South Indian temple architecture, classical music venues, and silk weaving boutiques.",
                "Architecture dravidienne traditionnelle, patrimoine musical et boutiques de soieries.",
                "حي تراثي في تشيناي يشتهر بالعمارة التقليدية والحرير الهندي الأصيل.",
                "13.0338513", "80.2697967", "/images/explore/south-heritage.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("mahabalipuram-chennai", "chennai", "chennai", "Mahabalipuram", "Mahabalipuram", "ماهاباليبورام",
                "Mahabalipuram UNESCO Shore Monuments", "Monuments côtiers de Mahabalipuram", "آثار ماهاباليبورام الساحلية",
                DestinationCategory.NEARBY_EXCURSION,
                "Ancient granite rock-cut coastal monuments along scenic East Coast Road south of Chennai.",
                "Monuments côtiers sculptés dans le granit le long de la route panoramique au sud de Chennai.",
                "آثار ساحلية منحوتة في الصخر على الساحل الجنوبي بالقرب من تشيناي.",
                "12.6164886", "80.1993748", "/images/explore/south-heritage.svg", RecoveryLevel.MODERATE, true);

        // Bangalore, Mysore & Kerala Recovery Destinations
        ensureDestination("lalbagh-bangalore", "bangalore", "bangalore", "Bangalore", "Bangalore", "بنغالور",
                "Lalbagh Botanical Garden", "Jardin botanique de Lalbagh", "حديقة لالباغ النباتية",
                DestinationCategory.NATURE_SCENIC,
                "Centuries-old glasshouse conservatory and shaded walking avenues ideal for mild-weather convalescence.",
                "Grand jardin botanique ombragé idéal pour une convalescence au climat tempéré.",
                "حديقة نباتية تاريخية وممرات ظليلة مثالية للنقاهة في طقس معتدل.",
                "12.9507432", "77.5847773", "/images/explore/garden-palace.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("bangalore-palace", "bangalore", "bangalore", "Bangalore", "Bangalore", "بنغالور",
                "Bangalore Palace Heritage Grounds", "Palais de Bangalore", "قصر بنغالور",
                DestinationCategory.HISTORICAL_MONUMENT,
                "19th-century Tudor-inspired palace museum and calm parkland in central Bangalore.",
                "Palais musée du XIXe siècle entouré d'un parc verdoyant au centre de Bangalore.",
                "قصر ومتحف تاريخي من القرن التاسع عشر محاط بحدائق هادئة وسط بنغالور.",
                "12.9987660", "77.5921071", "/images/explore/garden-palace.svg", RecoveryLevel.LIGHT, false);

        ensureDestination("mysore-palace", "mysore", "bangalore", "Mysore", "Mysore", "مايسور",
                "Mysore Royal Palace", "Palais royal de Mysore", "قصر مايسور الملكي",
                DestinationCategory.NEARBY_EXCURSION,
                "Ornate royal heritage palace and silk craft markets reachable via smooth highway/rail from Bangalore.",
                "Palais royal et marchés de soieries accessibles depuis Bangalore par route ou train.",
                "قصر ملكي أثري وأسواق الحرير التقليدية على مقربة من بنغالور.",
                "12.3051630", "76.6551749", "/images/explore/garden-palace.svg", RecoveryLevel.MODERATE, true);

        ensureDestination("munnar-kerala", "kerala", "bangalore,chennai", "Munnar (Kerala)", "Munnar (Kerala)", "مونار (كيرالا)",
                "Munnar Tea Hills (Kerala)", "Collines de thé de Munnar (Kerala)", "تلال الشاي في مونار (كيرالا)",
                DestinationCategory.NEARBY_EXCURSION,
                "Cool misty Western Ghats tea estates suited only for late post-recovery nature retreats if cleared.",
                "Plantations de thé en altitude adaptées uniquement aux séjours nature après accord médical.",
                "مزارع الشاي الخضراء الجبلية في كيرالا للرحلات الهادئة بعد التعافي وموافقة الطبيب.",
                "10.0889333", "77.0595248", "/images/explore/kerala-backwaters.svg", RecoveryLevel.ACTIVE, true);

        ensureDestination("alleppey-kerala", "kerala", "bangalore,chennai", "Alleppey (Kerala)", "Alleppey (Kerala)", "أليبي (كيرالا)",
                "Alleppey Backwaters (Kerala)", "Backwaters d'Alleppey (Kerala)", "القنوات المائية في أليبي (كيرالا)",
                DestinationCategory.NATURE_SCENIC,
                "Tranquil palm-lined coastal lagoons and gentle houseboat cruises suited to serene wellness recovery.",
                "Lagunes côtières paisibles et croisières douces en péniche propices au repos.",
                "بحيرات وقنوات مائية هادئة وسط النخيل مثالية للاسترخاء والنقاهة الهادئة.",
                "9.4980667", "76.3388484", "/images/explore/kerala-backwaters.svg", RecoveryLevel.LIGHT, true);
    }

    private void ensureDestination(
            String slug, String citySlug, String gatewayCities,
            String cityEn, String cityFr, String cityAr,
            String nameEn, String nameFr, String nameAr,
            DestinationCategory category,
            String summaryEn, String summaryFr, String summaryAr,
            String lat, String lon, String imagePath,
            RecoveryLevel level, boolean nearbyExcursion) {
        if (exploreDestinationRepository.findBySlugAndActiveTrue(slug).isPresent()) {
            return;
        }
        ExploreDestination d = new ExploreDestination();
        d.setSlug(slug);
        d.setCitySlug(citySlug);
        d.setGatewayCities(gatewayCities);
        d.setCityDisplayEn(cityEn);
        d.setCityDisplayFr(cityFr);
        d.setCityDisplayAr(cityAr);
        d.setNameEn(nameEn);
        d.setNameFr(nameFr);
        d.setNameAr(nameAr);
        d.setCategory(category);
        d.setSummaryEn(summaryEn);
        d.setSummaryFr(summaryFr);
        d.setSummaryAr(summaryAr);
        d.setLatitude(new BigDecimal(lat));
        d.setLongitude(new BigDecimal(lon));
        d.setImagePath(imagePath);
        d.setRecoveryLevel(level);
        d.setNearbyExcursion(nearbyExcursion);
        d.setActive(true);
        exploreDestinationRepository.save(d);
    }
}
