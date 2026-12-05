package com.carejourney.service;

import com.carejourney.dto.AdminMapHospitalDto;
import com.carejourney.dto.BulkHospitalPreviewRow;
import com.carejourney.dto.HospitalWizardForm;
import com.carejourney.entity.*;
import com.carejourney.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Handles admin hospital CRUD, the 9-step transactional wizard save,
 * status toggling, and CSV bulk preview/import.
 */
@Service
public class AdminHospitalService {

    private final HospitalRepository hospitalRepository;
    private final CityRepository cityRepository;
    private final TreatmentRepository treatmentRepository;
    private final FacilityRepository facilityRepository;
    private final StayRepository stayRepository;
    private final FileStorageService fileStorageService;

    public AdminHospitalService(
            HospitalRepository hospitalRepository,
            CityRepository cityRepository,
            TreatmentRepository treatmentRepository,
            FacilityRepository facilityRepository,
            StayRepository stayRepository,
            FileStorageService fileStorageService) {
        this.hospitalRepository = hospitalRepository;
        this.cityRepository = cityRepository;
        this.treatmentRepository = treatmentRepository;
        this.facilityRepository = facilityRepository;
        this.stayRepository = stayRepository;
        this.fileStorageService = fileStorageService;
    }

    @Transactional(readOnly = true)
    public List<Hospital> searchHospitals(String query) {
        List<Hospital> all = hospitalRepository.findAllByOrderByNameAsc();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return all.stream()
                .filter(h -> {
                    h.getCity().getName();
                    if (q.isEmpty()) return true;
                    return h.getName().toLowerCase(Locale.ROOT).contains(q)
                            || h.getCity().getName().toLowerCase(Locale.ROOT).contains(q);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminMapHospitalDto> findHospitalsForAdminCityMap(
            String cityName,
            BigDecimal cityLat,
            BigDecimal cityLon,
            BigDecimal minLat,
            BigDecimal maxLat,
            BigDecimal minLon,
            BigDecimal maxLon,
            String query) {
        List<AdminMapHospitalDto> all = hospitalRepository.findAllForAdminMap();
        String cNorm = cityName == null ? "" : cityName.trim().toLowerCase(Locale.ROOT);
        String qNorm = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        boolean hasCenter = AdminMapHospitalDto.isValidCoordinatePair(cityLat, cityLon);
        boolean hasBbox = minLat != null && maxLat != null && minLon != null && maxLon != null;

        return all.stream()
                .filter(h -> {
                    if (cNorm.isEmpty() && !hasCenter) {
                        return true;
                    }
                    boolean nameMatch = !cNorm.isEmpty() && (
                            (h.cityName() != null && h.cityName().toLowerCase(Locale.ROOT).contains(cNorm))
                                    || ("bengaluru".equals(cNorm) && "bangalore".equalsIgnoreCase(h.cityName()))
                                    || ("bangalore".equals(cNorm) && "bengaluru".equalsIgnoreCase(h.cityName()))
                                    || (h.publicAddress() != null && h.publicAddress().toLowerCase(Locale.ROOT).contains(cNorm)));
                    if (nameMatch) {
                        return true;
                    }
                    if (h.hasValidCoordinates() && hasBbox) {
                        boolean inBox = h.latitude().compareTo(minLat) >= 0 && h.latitude().compareTo(maxLat) <= 0
                                && h.longitude().compareTo(minLon) >= 0 && h.longitude().compareTo(maxLon) <= 0;
                        if (inBox) return true;
                    }
                    if (h.hasValidCoordinates() && hasCenter) {
                        double km = GeoapifyPlacesService.haversineKm(
                                cityLat.doubleValue(), cityLon.doubleValue(),
                                h.latitude().doubleValue(), h.longitude().doubleValue());
                        return km <= 50.0;
                    }
                    return false;
                })
                .filter(h -> {
                    if (qNorm.isEmpty()) return true;
                    return h.name().toLowerCase(Locale.ROOT).contains(qNorm)
                            || (h.cityName() != null && h.cityName().toLowerCase(Locale.ROOT).contains(qNorm))
                            || (h.publicAddress() != null && h.publicAddress().toLowerCase(Locale.ROOT).contains(qNorm));
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminMapHospitalDto> findHospitalsForAdminMap(
            Long cityId,
            String statusFilter,
            String coordsFilter,
            String query) {
        List<AdminMapHospitalDto> all = hospitalRepository.findAllForAdminMap();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String statusNorm = statusFilter == null ? "" : statusFilter.trim().toUpperCase(Locale.ROOT);
        String coordsNorm = coordsFilter == null ? "ALL" : coordsFilter.trim().toUpperCase(Locale.ROOT);

        return all.stream()
                .filter(h -> cityId == null || cityId.equals(h.cityId()))
                .filter(h -> statusNorm.isEmpty() || "ALL".equals(statusNorm) || statusNorm.equals(h.getStatusName()))
                .filter(h -> switch (coordsNorm) {
                    case "WITH_COORDS" -> h.hasValidCoordinates();
                    case "WITHOUT_COORDS" -> !h.hasValidCoordinates();
                    default -> true;
                })
                .filter(h -> {
                    if (q.isEmpty()) return true;
                    return h.name().toLowerCase(Locale.ROOT).contains(q)
                            || h.cityName().toLowerCase(Locale.ROOT).contains(q)
                            || (h.publicAddress() != null && h.publicAddress().toLowerCase(Locale.ROOT).contains(q));
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<Hospital> findHospitalById(Long id) {
        return id == null ? Optional.empty() : hospitalRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public HospitalWizardForm loadFormForEdit(Long hospitalId) {
        Hospital h = hospitalRepository.findById(hospitalId)
                .orElseThrow(() -> new IllegalArgumentException("Hospital not found"));
        HospitalWizardForm form = new HospitalWizardForm();
        form.setId(h.getId());
        form.setName(h.getName());
        form.setCityId(h.getCity().getId());
        form.setAddress(h.getAddress());
        form.setFormattedAddress(h.getFormattedAddress());
        form.setLatitude(h.getLatitude());
        form.setLongitude(h.getLongitude());
        form.setMapUrl(h.getMapUrl());
        form.setEstablishedYear(h.getEstablishedYear());
        form.setDescription(h.getDescription());
        form.setStatus(h.getStatus());
        form.setNabhAccredited(h.isNabhAccredited());
        form.setJciAccredited(h.isJciAccredited());
        form.setRating(h.getRating());
        form.setBeds(h.getBeds());
        form.setDeskContactName(h.getDeskContactName());
        form.setDeskEmail(h.getDeskEmail());
        form.setDeskWhatsapp(h.getDeskWhatsapp());
        form.setAirportDistanceKm(h.getAirportDistanceKm());

        for (HospitalTreatment ht : h.getTreatments()) {
            HospitalWizardForm.TreatmentRow row = new HospitalWizardForm.TreatmentRow();
            row.setTreatmentId(ht.getTreatment().getId());
            row.setPriceInr(ht.getPriceInr());
            row.setPriceMaxInr(ht.getPriceMaxInr());
            row.setPriceOnRequest(ht.isPriceOnRequest());
            row.setSourceNote(ht.getSourceNote());
            row.setStayDays(ht.getStayDays());
            row.setRecoveryDays(ht.getRecoveryDays());
            form.getTreatments().add(row);
        }

        for (Doctor d : h.getDoctors()) {
            HospitalWizardForm.DoctorRow row = new HospitalWizardForm.DoctorRow();
            row.setName(d.getName());
            row.setSpecialty(d.getSpecialty());
            row.setQualification(d.getQualification());
            row.setExperienceYears(d.getExperienceYears());
            row.setExistingPhotoPath(d.getPhotoPath());
            form.getDoctors().add(row);
        }

        for (Facility f : h.getFacilities()) {
            form.getFacilityIds().add(f.getId());
        }
        for (HospitalLanguage hl : h.getLanguages()) {
            form.getLanguages().add(hl.getLanguage());
        }

        int idx = 0;
        for (HospitalPhoto p : h.getPhotos()) {
            form.getExistingPhotoPaths().add(p.getPath());
            if (p.isCover()) {
                form.setCoverIndex(idx);
            }
            idx++;
        }

        for (Stay s : stayRepository.findByHospitalIdOrderByDistanceKmAsc(h.getId())) {
            HospitalWizardForm.StayRow sr = new HospitalWizardForm.StayRow();
            sr.setName(s.getName());
            sr.setType(s.getType());
            sr.setPricePerNightInr(s.getPricePerNightInr());
            sr.setDistanceKm(s.getDistanceKm());
            form.getStays().add(sr);
        }
        return form;
    }

    /**
     * Saves the complete hospital profile (basic info, new city if entered, accreditations,
     * treatments, doctors + photos, facilities, languages, desk, gallery, and stays)
     * in ONE @Transactional unit.
     */
    @Transactional
    public Hospital saveHospitalWizard(
            HospitalWizardForm form,
            List<MultipartFile> doctorPhotoFiles,
            List<MultipartFile> hospitalPhotoFiles) {

        validateCoordinates(form.getLatitude(), form.getLongitude());

        City city = resolveOrCreateCity(form.getCityId(), form.getNewCityName());

        Hospital hospital = form.getId() != null
                ? hospitalRepository.findById(form.getId())
                        .orElseThrow(() -> new IllegalArgumentException("Hospital not found"))
                : new Hospital();

        hospital.setName(form.getName().trim());
        if (hospital.getSlug() == null || hospital.getSlug().isBlank()) {
            hospital.setSlug(uniqueHospitalSlug(form.getName()));
        }
        hospital.setCity(city);
        hospital.setAddress(form.getAddress().trim());
        hospital.setFormattedAddress(blankToNull(form.getFormattedAddress()));
        hospital.setLatitude(form.getLatitude());
        hospital.setLongitude(form.getLongitude());
        hospital.setMapUrl(blankToNull(form.getMapUrl()));
        hospital.setEstablishedYear(form.getEstablishedYear());
        hospital.setDescription(form.getDescription() != null ? form.getDescription().trim() : "");
        hospital.setNabhAccredited(form.isNabhAccredited());
        hospital.setJciAccredited(form.isJciAccredited());
        hospital.setRating(form.getRating());
        hospital.setBeds(form.getBeds());
        hospital.setStatus(form.getStatus() != null ? form.getStatus() : HospitalStatus.DRAFT);
        hospital.setDeskContactName(blankToNull(form.getDeskContactName()));
        hospital.setDeskEmail(blankToNull(form.getDeskEmail()));
        hospital.setDeskWhatsapp(blankToNull(form.getDeskWhatsapp()));
        hospital.setAirportDistanceKm(form.getAirportDistanceKm());
        hospital.setSampleData(false);

        // Step 3: Treatments (clear and re-apply cleanly)
        hospital.getTreatments().clear();
        Set<Long> seenTreatments = new HashSet<>();
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        for (HospitalWizardForm.TreatmentRow row : form.getTreatments()) {
            boolean hasPrice = row.getPriceInr() != null && row.getPriceInr() > 0;
            if (!row.isPriceOnRequest() && !hasPrice) {
                continue;
            }
            Treatment treatment = resolveOrCreateTreatment(row);
            if (treatment == null || !seenTreatments.add(treatment.getId())) {
                continue;
            }
            HospitalTreatment ht = new HospitalTreatment();
            ht.setHospital(hospital);
            ht.setTreatment(treatment);
            if (row.isPriceOnRequest()) {
                ht.setPriceOnRequest(true);
                ht.setPriceInr(null);
                ht.setPriceMaxInr(null);
            } else {
                ht.setPriceOnRequest(false);
                ht.setPriceInr(row.getPriceInr());
                Integer max = row.getPriceMaxInr();
                ht.setPriceMaxInr(max != null && max > row.getPriceInr() ? max : null);
            }
            ht.setSourceNote(blankToNull(row.getSourceNote()));
            ht.setSamplePrice(false);
            ht.setLastUpdatedAt(now);
            ht.setStayDays(row.getStayDays() != null ? row.getStayDays() : 3);
            ht.setRecoveryDays(row.getRecoveryDays() != null ? row.getRecoveryDays() : 7);
            hospital.getTreatments().add(ht);
        }

        // Step 4: Doctors
        hospital.getDoctors().clear();
        List<HospitalWizardForm.DoctorRow> docRows = form.getDoctors();
        for (int i = 0; i < docRows.size(); i++) {
            HospitalWizardForm.DoctorRow dr = docRows.get(i);
            if (dr.getName() == null || dr.getName().isBlank()) {
                continue;
            }
            Doctor d = new Doctor();
            d.setHospital(hospital);
            d.setName(dr.getName().trim());
            d.setSpecialty(dr.getSpecialty() != null && !dr.getSpecialty().isBlank() ? dr.getSpecialty().trim() : "Specialist");
            d.setQualification(dr.getQualification() != null && !dr.getQualification().isBlank() ? dr.getQualification().trim() : "MD");
            d.setExperienceYears(dr.getExperienceYears() != null ? dr.getExperienceYears() : 5);

            String uploadedPhoto = null;
            if (doctorPhotoFiles != null && i < doctorPhotoFiles.size()) {
                MultipartFile mf = doctorPhotoFiles.get(i);
                if (mf != null && !mf.isEmpty()) {
                    uploadedPhoto = fileStorageService.storeHospitalMedia(mf);
                }
            }
            d.setPhotoPath(uploadedPhoto != null
                    ? uploadedPhoto
                    : (blankToNull(dr.getExistingPhotoPath()) != null
                            ? dr.getExistingPhotoPath()
                            : "/images/doctors/doctor-placeholder.svg"));
            hospital.getDoctors().add(d);
        }

        // Step 5: Facilities & Languages
        hospital.getFacilities().clear();
        if (form.getFacilityIds() != null && !form.getFacilityIds().isEmpty()) {
            hospital.getFacilities().addAll(facilityRepository.findAllById(form.getFacilityIds()));
        }

        hospital.getLanguages().clear();
        Set<String> langSet = new LinkedHashSet<>();
        if (form.getLanguages() != null) {
            form.getLanguages().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).forEach(langSet::add);
        }
        if (form.getCustomLanguages() != null && !form.getCustomLanguages().isBlank()) {
            for (String token : form.getCustomLanguages().split(",")) {
                if (!token.isBlank()) {
                    langSet.add(token.trim());
                }
            }
        }
        for (String langName : langSet) {
            HospitalLanguage hl = new HospitalLanguage();
            hl.setHospital(hospital);
            hl.setLanguage(langName);
            hospital.getLanguages().add(hl);
        }

        // Step 7: Photos
        hospital.getPhotos().clear();
        List<String> allPhotoPaths = new ArrayList<>();
        if (form.getExistingPhotoPaths() != null) {
            form.getExistingPhotoPaths().stream().filter(p -> p != null && !p.isBlank()).forEach(allPhotoPaths::add);
        }
        if (hospitalPhotoFiles != null) {
            for (MultipartFile mf : hospitalPhotoFiles) {
                if (mf != null && !mf.isEmpty()) {
                    allPhotoPaths.add(fileStorageService.storeHospitalMedia(mf));
                }
            }
        }
        if (allPhotoPaths.isEmpty()) {
            allPhotoPaths.add("/images/hospitals/hospital-1.svg");
        }
        int coverIdx = form.getCoverIndex() != null ? form.getCoverIndex() : 0;
        if (coverIdx < 0 || coverIdx >= allPhotoPaths.size()) {
            coverIdx = 0;
        }
        for (int i = 0; i < allPhotoPaths.size(); i++) {
            HospitalPhoto hp = new HospitalPhoto();
            hp.setHospital(hospital);
            hp.setPath(allPhotoPaths.get(i));
            hp.setSortOrder(i);
            hp.setCover(i == coverIdx);
            hospital.getPhotos().add(hp);
        }

        Hospital saved = hospitalRepository.save(hospital);

        // Step 8: Nearby Stays linked to this hospital
        List<Stay> existingStays = stayRepository.findByHospitalIdOrderByDistanceKmAsc(saved.getId());
        stayRepository.deleteAll(existingStays);
        for (HospitalWizardForm.StayRow sr : form.getStays()) {
            if (sr.getName() == null || sr.getName().isBlank() || sr.getPricePerNightInr() == null || sr.getPricePerNightInr() <= 0) {
                continue;
            }
            Stay stay = new Stay();
            stay.setCity(city);
            stay.setHospital(saved);
            stay.setName(sr.getName().trim());
            stay.setType(sr.getType() != null ? sr.getType() : StayType.HOTEL);
            stay.setPricePerNightInr(sr.getPricePerNightInr());
            stay.setDistanceKm(sr.getDistanceKm() != null ? sr.getDistanceKm() : BigDecimal.ONE);
            stayRepository.save(stay);
        }

        return saved;
    }

    @Transactional
    public void toggleStatus(Long id) {
        Hospital h = hospitalRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Hospital not found"));
        h.setStatus(h.getStatus() == HospitalStatus.PUBLISHED ? HospitalStatus.DRAFT : HospitalStatus.PUBLISHED);
        hospitalRepository.save(h);
    }

    @Transactional
    public void deleteHospital(Long id) {
        Hospital h = hospitalRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Hospital not found"));
        List<Stay> stays = stayRepository.findByHospitalIdOrderByDistanceKmAsc(id);
        for (Stay s : stays) {
            s.setHospital(null);
        }
        stayRepository.saveAll(stays);
        hospitalRepository.delete(h);
    }

    public List<BulkHospitalPreviewRow> parseCsvPreview(MultipartFile file) {
        List<BulkHospitalPreviewRow> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int rowNum = 0;
            while ((line = reader.readLine()) != null) {
                rowNum++;
                if (line.isBlank()) continue;
                if (rowNum == 1 && line.toLowerCase(Locale.ROOT).startsWith("name,")) {
                    continue; // header row
                }
                String[] cols = splitCsvLine(line);
                List<String> errors = new ArrayList<>();
                String name = cols.length > 0 ? cols[0].trim() : "";
                String cityName = cols.length > 1 ? cols[1].trim() : "";
                String address = cols.length > 2 ? cols[2].trim() : "";
                boolean jci = cols.length > 3 && Boolean.parseBoolean(cols[3].trim());
                boolean nabh = cols.length > 4 && Boolean.parseBoolean(cols[4].trim());
                BigDecimal rating = parseDecimal(cols.length > 5 ? cols[5].trim() : "", "Rating", errors);
                Integer beds = parsePositiveInt(cols.length > 6 ? cols[6].trim() : "", "Beds", errors);
                String status = cols.length > 7 && !cols[7].isBlank() ? cols[7].trim().toUpperCase(Locale.ROOT) : "DRAFT";
                Integer kneePrice = parseOptionalPositiveInt(cols.length > 8 ? cols[8].trim() : "", "Knee Price INR", errors);
                Integer heartPrice = parseOptionalPositiveInt(cols.length > 9 ? cols[9].trim() : "", "Heart Bypass Price INR", errors);
                Integer kneePriceMax = parseOptionalPositiveInt(cols.length > 10 ? cols[10].trim() : "", "Knee Max Price INR", errors);
                Integer heartPriceMax = parseOptionalPositiveInt(cols.length > 11 ? cols[11].trim() : "", "Heart Max Price INR", errors);
                boolean priceOnRequest = cols.length > 12 && Boolean.parseBoolean(cols[12].trim());
                String sourceNote = cols.length > 13 ? blankToNull(cols[13]) : null;

                if (name.isBlank()) errors.add("Name is required");
                if (cityName.isBlank()) errors.add("City is required");
                if (address.isBlank()) errors.add("Address is required");
                if (rating != null && (rating.compareTo(BigDecimal.ZERO) < 0 || rating.compareTo(new BigDecimal("5.0")) > 0)) {
                    errors.add("Rating must be between 0.0 and 5.0");
                }
                if (!"DRAFT".equals(status) && !"PUBLISHED".equals(status)) {
                    errors.add("Status must be DRAFT or PUBLISHED");
                }
                if (kneePrice != null && kneePriceMax != null && kneePriceMax < kneePrice) {
                    errors.add("Knee Max Price INR must be >= Knee Price INR");
                }
                if (heartPrice != null && heartPriceMax != null && heartPriceMax < heartPrice) {
                    errors.add("Heart Max Price INR must be >= Heart Bypass Price INR");
                }

                rows.add(new BulkHospitalPreviewRow(
                        rowNum, name, cityName, address, jci, nabh, rating, beds, status,
                        kneePrice, heartPrice, kneePriceMax, heartPriceMax, priceOnRequest, sourceNote, errors));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read CSV file.", ex);
        }
        return rows;
    }

    @Transactional
    public int importValidPreviewRows(List<BulkHospitalPreviewRow> rows) {
        Treatment knee = treatmentRepository.findBySlug("knee-replacement").orElse(null);
        Treatment heart = treatmentRepository.findBySlug("heart-bypass").orElse(null);

        int count = 0;
        for (BulkHospitalPreviewRow r : rows) {
            if (!r.isValid()) continue;
            City city = resolveOrCreateCity(null, r.cityName());
            Hospital h = new Hospital();
            h.setName(r.name());
            h.setSlug(uniqueHospitalSlug(r.name()));
            h.setCity(city);
            h.setAddress(r.address());
            h.setJciAccredited(r.jci());
            h.setNabhAccredited(r.nabh());
            h.setRating(r.rating());
            h.setBeds(r.beds());
            h.setStatus(HospitalStatus.valueOf(r.status()));
            h.setSampleData(false);

            HospitalPhoto photo = new HospitalPhoto();
            photo.setHospital(h);
            photo.setPath("/images/hospitals/hospital-1.svg");
            photo.setSortOrder(0);
            photo.setCover(true);
            h.getPhotos().add(photo);

            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            if (knee != null && (r.priceOnRequest() || r.kneePriceInr() != null)) {
                HospitalTreatment ht = new HospitalTreatment();
                ht.setHospital(h);
                ht.setTreatment(knee);
                if (r.priceOnRequest() && r.kneePriceInr() == null) {
                    ht.setPriceOnRequest(true);
                    ht.setPriceInr(null);
                } else {
                    ht.setPriceOnRequest(false);
                    ht.setPriceInr(r.kneePriceInr());
                    ht.setPriceMaxInr(r.kneePriceMaxInr());
                }
                ht.setSourceNote(r.sourceNote());
                ht.setSamplePrice(false);
                ht.setLastUpdatedAt(now);
                h.getTreatments().add(ht);
            }
            if (heart != null && (r.priceOnRequest() || r.heartPriceInr() != null)) {
                HospitalTreatment ht = new HospitalTreatment();
                ht.setHospital(h);
                ht.setTreatment(heart);
                if (r.priceOnRequest() && r.heartPriceInr() == null) {
                    ht.setPriceOnRequest(true);
                    ht.setPriceInr(null);
                } else {
                    ht.setPriceOnRequest(false);
                    ht.setPriceInr(r.heartPriceInr());
                    ht.setPriceMaxInr(r.heartPriceMaxInr());
                }
                ht.setSourceNote(r.sourceNote());
                ht.setSamplePrice(false);
                ht.setLastUpdatedAt(now);
                h.getTreatments().add(ht);
            }
            hospitalRepository.save(h);
            count++;
        }
        return count;
    }

    private City resolveOrCreateCity(Long cityId, String newCityName) {
        if (newCityName != null && !newCityName.isBlank()) {
            String slug = slugify(newCityName);
            return cityRepository.findBySlug(slug).orElseGet(() -> {
                City c = new City();
                c.setName(newCityName.trim());
                c.setSlug(slug);
                c.setCountry("India");
                c.setActive(true);
                return cityRepository.save(c);
            });
        }
        if (cityId == null) {
            throw new IllegalArgumentException("Please select a city or enter a new city name.");
        }
        return cityRepository.findById(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Selected city not found."));
    }

    private Treatment resolveOrCreateTreatment(HospitalWizardForm.TreatmentRow row) {
        if (row.getNewTreatmentName() != null && !row.getNewTreatmentName().isBlank()) {
            String name = row.getNewTreatmentName().trim();
            String slug = slugify(name);
            return treatmentRepository.findBySlug(slug).orElseGet(() -> {
                Treatment t = new Treatment();
                t.setName(name);
                t.setSlug(slug);
                t.setNameFr(row.getNewTreatmentFr() != null && !row.getNewTreatmentFr().isBlank() ? row.getNewTreatmentFr().trim() : name);
                t.setNameAr(row.getNewTreatmentAr() != null && !row.getNewTreatmentAr().isBlank() ? row.getNewTreatmentAr().trim() : name);
                return treatmentRepository.save(t);
            });
        }
        if (row.getTreatmentId() == null) {
            return null;
        }
        return treatmentRepository.findById(row.getTreatmentId()).orElse(null);
    }

    private String uniqueHospitalSlug(String name) {
        String base = slugify(name);
        String candidate = base;
        int n = 2;
        while (hospitalRepository.findBySlug(candidate).isPresent()) {
            candidate = base + "-" + n++;
        }
        return candidate;
    }

    public static String slugify(String raw) {
        String s = raw == null ? "item" : raw.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "item-" + System.currentTimeMillis() : s;
    }

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private String[] splitCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    private BigDecimal parseDecimal(String val, String field, List<String> errors) {
        try {
            return new BigDecimal(val);
        } catch (Exception ex) {
            errors.add(field + " must be a valid number");
            return null;
        }
    }

    private Integer parsePositiveInt(String val, String field, List<String> errors) {
        try {
            int n = Integer.parseInt(val);
            if (n <= 0) {
                errors.add(field + " must be > 0");
                return null;
            }
            return n;
        } catch (Exception ex) {
            errors.add(field + " must be an integer");
            return null;
        }
    }

    private Integer parseOptionalPositiveInt(String val, String field, List<String> errors) {
        if (val == null || val.isBlank()) return null;
        return parsePositiveInt(val, field, errors);
    }

    private static void validateCoordinates(BigDecimal latitude, BigDecimal longitude) {
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException(
                    "Both latitude and longitude must be provided together, or clear both.");
        }
        if (latitude == null) {
            return;
        }
        if (latitude.compareTo(new BigDecimal("-90")) < 0 || latitude.compareTo(new BigDecimal("90")) > 0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90.");
        }
        if (longitude.compareTo(new BigDecimal("-180")) < 0 || longitude.compareTo(new BigDecimal("180")) > 0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180.");
        }
    }
}
