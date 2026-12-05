package com.carejourney.dto;

import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.StayType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Form backing object for the 9-step Add/Edit Hospital Bootstrap wizard.
 */
public class HospitalWizardForm {

    private Long id;

    // Step 1: Basic Info
    @NotBlank(message = "Hospital name is required.")
    private String name;
    private Long cityId;
    private String newCityName;
    @NotBlank(message = "Address is required.")
    private String address;
    private String formattedAddress;

    @DecimalMin(value = "-90.0", inclusive = true, message = "Latitude must be between -90 and 90.")
    @DecimalMax(value = "90.0", inclusive = true, message = "Latitude must be between -90 and 90.")
    private BigDecimal latitude;

    @DecimalMin(value = "-180.0", inclusive = true, message = "Longitude must be between -180 and 180.")
    @DecimalMax(value = "180.0", inclusive = true, message = "Longitude must be between -180 and 180.")
    private BigDecimal longitude;

    private String mapUrl;
    private Integer establishedYear;
    private String description;
    @NotNull
    private HospitalStatus status = HospitalStatus.DRAFT;

    // Step 2: Accreditation & Rating
    private boolean nabhAccredited;
    private boolean jciAccredited;
    @NotNull
    @DecimalMin("0.0")
    @DecimalMax("5.0")
    private BigDecimal rating = new BigDecimal("4.5");
    @NotNull
    @Min(1)
    private Integer beds = 150;

    // Step 3: Treatments & Prices (repeatable rows + optional inline new treatment)
    private List<TreatmentRow> treatments = new ArrayList<>();

    // Step 4: Doctors (repeatable rows)
    private List<DoctorRow> doctors = new ArrayList<>();

    // Step 5: Facilities & Languages
    private List<Long> facilityIds = new ArrayList<>();
    private List<String> languages = new ArrayList<>();
    private String customLanguages;

    // Step 6: International Patient Desk
    private String deskContactName;
    private String deskEmail;
    private String deskWhatsapp;
    private BigDecimal airportDistanceKm;

    // Step 7: Photos (existing paths + selected cover index)
    private List<String> existingPhotoPaths = new ArrayList<>();
    private Integer coverIndex = 0;

    // Step 8: Nearby Stays
    private List<StayRow> stays = new ArrayList<>();

    public static class TreatmentRow {
        private Long treatmentId;
        private String newTreatmentName;
        private String newTreatmentFr;
        private String newTreatmentAr;
        private Integer priceInr;
        private Integer priceMaxInr;
        private boolean priceOnRequest;
        private String sourceNote;
        private Integer stayDays = 3;
        private Integer recoveryDays = 7;

        public Long getTreatmentId() { return treatmentId; }
        public void setTreatmentId(Long treatmentId) { this.treatmentId = treatmentId; }
        public String getNewTreatmentName() { return newTreatmentName; }
        public void setNewTreatmentName(String newTreatmentName) { this.newTreatmentName = newTreatmentName; }
        public String getNewTreatmentFr() { return newTreatmentFr; }
        public void setNewTreatmentFr(String newTreatmentFr) { this.newTreatmentFr = newTreatmentFr; }
        public String getNewTreatmentAr() { return newTreatmentAr; }
        public void setNewTreatmentAr(String newTreatmentAr) { this.newTreatmentAr = newTreatmentAr; }
        public Integer getPriceInr() { return priceInr; }
        public void setPriceInr(Integer priceInr) { this.priceInr = priceInr; }
        public Integer getPriceMaxInr() { return priceMaxInr; }
        public void setPriceMaxInr(Integer priceMaxInr) { this.priceMaxInr = priceMaxInr; }
        public boolean isPriceOnRequest() { return priceOnRequest; }
        public void setPriceOnRequest(boolean priceOnRequest) { this.priceOnRequest = priceOnRequest; }
        public String getSourceNote() { return sourceNote; }
        public void setSourceNote(String sourceNote) { this.sourceNote = sourceNote; }
        public Integer getStayDays() { return stayDays; }
        public void setStayDays(Integer stayDays) { this.stayDays = stayDays; }
        public Integer getRecoveryDays() { return recoveryDays; }
        public void setRecoveryDays(Integer recoveryDays) { this.recoveryDays = recoveryDays; }
    }

    public static class DoctorRow {
        private String name;
        private String specialty;
        private String qualification;
        private Integer experienceYears = 10;
        private String existingPhotoPath;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getSpecialty() { return specialty; }
        public void setSpecialty(String specialty) { this.specialty = specialty; }
        public String getQualification() { return qualification; }
        public void setQualification(String qualification) { this.qualification = qualification; }
        public Integer getExperienceYears() { return experienceYears; }
        public void setExperienceYears(Integer experienceYears) { this.experienceYears = experienceYears; }
        public String getExistingPhotoPath() { return existingPhotoPath; }
        public void setExistingPhotoPath(String existingPhotoPath) { this.existingPhotoPath = existingPhotoPath; }
    }

    public static class StayRow {
        private String name;
        private StayType type = StayType.HOTEL;
        private Integer pricePerNightInr;
        private BigDecimal distanceKm = BigDecimal.ONE;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public StayType getType() { return type; }
        public void setType(StayType type) { this.type = type; }
        public Integer getPricePerNightInr() { return pricePerNightInr; }
        public void setPricePerNightInr(Integer pricePerNightInr) { this.pricePerNightInr = pricePerNightInr; }
        public BigDecimal getDistanceKm() { return distanceKm; }
        public void setDistanceKm(BigDecimal distanceKm) { this.distanceKm = distanceKm; }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getCityId() { return cityId; }
    public void setCityId(Long cityId) { this.cityId = cityId; }
    public String getNewCityName() { return newCityName; }
    public void setNewCityName(String newCityName) { this.newCityName = newCityName; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getFormattedAddress() { return formattedAddress; }
    public void setFormattedAddress(String formattedAddress) { this.formattedAddress = formattedAddress; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public String getMapUrl() { return mapUrl; }
    public void setMapUrl(String mapUrl) { this.mapUrl = mapUrl; }
    public Integer getEstablishedYear() { return establishedYear; }
    public void setEstablishedYear(Integer establishedYear) { this.establishedYear = establishedYear; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public HospitalStatus getStatus() { return status; }
    public void setStatus(HospitalStatus status) { this.status = status; }
    public boolean isNabhAccredited() { return nabhAccredited; }
    public void setNabhAccredited(boolean nabhAccredited) { this.nabhAccredited = nabhAccredited; }
    public boolean isJciAccredited() { return jciAccredited; }
    public void setJciAccredited(boolean jciAccredited) { this.jciAccredited = jciAccredited; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public Integer getBeds() { return beds; }
    public void setBeds(Integer beds) { this.beds = beds; }
    public List<TreatmentRow> getTreatments() { return treatments; }
    public void setTreatments(List<TreatmentRow> treatments) { this.treatments = treatments != null ? treatments : new ArrayList<>(); }
    public List<DoctorRow> getDoctors() { return doctors; }
    public void setDoctors(List<DoctorRow> doctors) { this.doctors = doctors != null ? doctors : new ArrayList<>(); }
    public List<Long> getFacilityIds() { return facilityIds; }
    public void setFacilityIds(List<Long> facilityIds) { this.facilityIds = facilityIds != null ? facilityIds : new ArrayList<>(); }
    public List<String> getLanguages() { return languages; }
    public void setLanguages(List<String> languages) { this.languages = languages != null ? languages : new ArrayList<>(); }
    public String getCustomLanguages() { return customLanguages; }
    public void setCustomLanguages(String customLanguages) { this.customLanguages = customLanguages; }
    public String getDeskContactName() { return deskContactName; }
    public void setDeskContactName(String deskContactName) { this.deskContactName = deskContactName; }
    public String getDeskEmail() { return deskEmail; }
    public void setDeskEmail(String deskEmail) { this.deskEmail = deskEmail; }
    public String getDeskWhatsapp() { return deskWhatsapp; }
    public void setDeskWhatsapp(String deskWhatsapp) { this.deskWhatsapp = deskWhatsapp; }
    public BigDecimal getAirportDistanceKm() { return airportDistanceKm; }
    public void setAirportDistanceKm(BigDecimal airportDistanceKm) { this.airportDistanceKm = airportDistanceKm; }
    public List<String> getExistingPhotoPaths() { return existingPhotoPaths; }
    public void setExistingPhotoPaths(List<String> existingPhotoPaths) { this.existingPhotoPaths = existingPhotoPaths != null ? existingPhotoPaths : new ArrayList<>(); }
    public Integer getCoverIndex() { return coverIndex; }
    public void setCoverIndex(Integer coverIndex) { this.coverIndex = coverIndex; }
    public List<StayRow> getStays() { return stays; }
    public void setStays(List<StayRow> stays) { this.stays = stays != null ? stays : new ArrayList<>(); }
}
