package com.carejourney.dto;

import com.carejourney.entity.RequestStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * Form backing DTO for admin editing of a registered PatientRequest,
 * reusing the same Bean Validation constraints as QuoteRequestForm.
 */
public class PatientEditForm {

    @NotBlank(message = "{quote.error.nameRequired}")
    @Size(max = 140, message = "{quote.error.maxLength}")
    private String name;

    @NotBlank(message = "{quote.error.contactRequired}")
    @Size(max = 180, message = "{quote.error.maxLength}")
    private String contact;

    @NotBlank(message = "{quote.error.countryRequired}")
    @Size(min = 2, max = 2, message = "{quote.error.countryRequired}")
    private String countryCode;

    private String regionCode;

    private String treatmentSlug;

    @Size(max = 3, message = "{quote.error.maxHospitals}")
    private List<String> preferredHospitalSlugs = new ArrayList<>();

    @NotNull(message = "{quote.error.daysRequired}")
    @Min(value = 1, message = "{quote.error.daysRange}")
    @Max(value = 365, message = "{quote.error.daysRange}")
    private Integer days = 7;

    private List<String> addons = new ArrayList<>();

    @Size(max = 2000, message = "{quote.error.notesLength}")
    private String notes;

    @NotNull
    private RequestStatus status = RequestStatus.NEW;

    @Size(max = 2000, message = "{quote.error.notesLength}")
    private String adminNotes;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public String getRegionCode() {
        return regionCode;
    }

    public void setRegionCode(String regionCode) {
        this.regionCode = regionCode;
    }

    public String getTreatmentSlug() {
        return treatmentSlug;
    }

    public void setTreatmentSlug(String treatmentSlug) {
        this.treatmentSlug = treatmentSlug;
    }

    public List<String> getPreferredHospitalSlugs() {
        return preferredHospitalSlugs;
    }

    public void setPreferredHospitalSlugs(List<String> preferredHospitalSlugs) {
        this.preferredHospitalSlugs = preferredHospitalSlugs != null ? preferredHospitalSlugs : new ArrayList<>();
    }

    public Integer getDays() {
        return days;
    }

    public void setDays(Integer days) {
        this.days = days;
    }

    public List<String> getAddons() {
        return addons;
    }

    public void setAddons(List<String> addons) {
        this.addons = addons != null ? addons : new ArrayList<>();
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public RequestStatus getStatus() {
        return status;
    }

    public void setStatus(RequestStatus status) {
        this.status = status;
    }

    public String getAdminNotes() {
        return adminNotes;
    }

    public void setAdminNotes(String adminNotes) {
        this.adminNotes = adminNotes;
    }
}
