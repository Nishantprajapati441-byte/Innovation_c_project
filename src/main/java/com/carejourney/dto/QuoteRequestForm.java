package com.carejourney.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Form backing object for the public medical quote & travel assistance form,
 * validated with Jakarta Bean Validation.
 */
public class QuoteRequestForm {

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

    private String preferredCurrency;

    private String treatmentSlug;

    private String citySlug;

    @Size(max = 3, message = "{quote.error.maxHospitals}")
    private List<String> preferredHospitalSlugs = new ArrayList<>();

    @NotNull(message = "{quote.error.daysRequired}")
    @Min(value = 1, message = "{quote.error.daysRange}")
    @Max(value = 365, message = "{quote.error.daysRange}")
    private Integer days = 10;

    private List<String> addons = new ArrayList<>();

    @Size(max = 2000, message = "{quote.error.notesLength}")
    private String notes;

    /**
     * Explicit acknowledgement of CareJourney's private enquiry storage & Privacy Policy.
     */
    @AssertTrue(message = "{quote.error.privacyConsentRequired}")
    private boolean privacyConsent;

    // Optional Explore India travel planner fields
    private boolean exploreEnabled = false;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate treatmentStartDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate treatmentEndDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate sightseeingStartDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate sightseeingEndDate;

    private Integer travellerCount = 1;
    private Integer companionCount = 0;
    private String accommodationTier = "STANDARD";
    private String budgetTier = "STANDARD";
    private String travelCurrency;
    private String travelPreferences;
    private List<String> selectedDestinationSlugs = new ArrayList<>();
    private Long estimatedTourismMinInr;
    private Long estimatedTourismMaxInr;
    private String budgetBreakdownJson;
    private String itineraryJson;

    @Size(max = 400)
    private String externalHospitalPreference;

    /**
     * Hidden anti-spam honeypot field. Real users leave this empty.
     */
    private String website;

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

    public String getPreferredCurrency() {
        return preferredCurrency;
    }

    public void setPreferredCurrency(String preferredCurrency) {
        this.preferredCurrency = preferredCurrency;
    }

    public String getTreatmentSlug() {
        return treatmentSlug;
    }

    public void setTreatmentSlug(String treatmentSlug) {
        this.treatmentSlug = treatmentSlug;
    }

    public String getCitySlug() {
        return citySlug;
    }

    public void setCitySlug(String citySlug) {
        this.citySlug = citySlug;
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

    public boolean isPrivacyConsent() {
        return privacyConsent;
    }

    public void setPrivacyConsent(boolean privacyConsent) {
        this.privacyConsent = privacyConsent;
    }

    public boolean isExploreEnabled() { return exploreEnabled; }
    public void setExploreEnabled(boolean exploreEnabled) { this.exploreEnabled = exploreEnabled; }

    public LocalDate getTreatmentStartDate() { return treatmentStartDate; }
    public void setTreatmentStartDate(LocalDate treatmentStartDate) { this.treatmentStartDate = treatmentStartDate; }

    public LocalDate getTreatmentEndDate() { return treatmentEndDate; }
    public void setTreatmentEndDate(LocalDate treatmentEndDate) { this.treatmentEndDate = treatmentEndDate; }

    public LocalDate getSightseeingStartDate() { return sightseeingStartDate; }
    public void setSightseeingStartDate(LocalDate sightseeingStartDate) { this.sightseeingStartDate = sightseeingStartDate; }

    public LocalDate getSightseeingEndDate() { return sightseeingEndDate; }
    public void setSightseeingEndDate(LocalDate sightseeingEndDate) { this.sightseeingEndDate = sightseeingEndDate; }

    public Integer getTravellerCount() { return travellerCount; }
    public void setTravellerCount(Integer travellerCount) { this.travellerCount = travellerCount; }

    public Integer getCompanionCount() { return companionCount; }
    public void setCompanionCount(Integer companionCount) { this.companionCount = companionCount; }

    public String getAccommodationTier() { return accommodationTier; }
    public void setAccommodationTier(String accommodationTier) { this.accommodationTier = accommodationTier; }

    public String getBudgetTier() { return budgetTier; }
    public void setBudgetTier(String budgetTier) { this.budgetTier = budgetTier; }

    public String getTravelCurrency() { return travelCurrency; }
    public void setTravelCurrency(String travelCurrency) { this.travelCurrency = travelCurrency; }

    public String getTravelPreferences() { return travelPreferences; }
    public void setTravelPreferences(String travelPreferences) { this.travelPreferences = travelPreferences; }

    public List<String> getSelectedDestinationSlugs() { return selectedDestinationSlugs; }
    public void setSelectedDestinationSlugs(List<String> selectedDestinationSlugs) {
        this.selectedDestinationSlugs = selectedDestinationSlugs != null ? selectedDestinationSlugs : new ArrayList<>();
    }

    public Long getEstimatedTourismMinInr() { return estimatedTourismMinInr; }
    public void setEstimatedTourismMinInr(Long estimatedTourismMinInr) { this.estimatedTourismMinInr = estimatedTourismMinInr; }

    public Long getEstimatedTourismMaxInr() { return estimatedTourismMaxInr; }
    public void setEstimatedTourismMaxInr(Long estimatedTourismMaxInr) { this.estimatedTourismMaxInr = estimatedTourismMaxInr; }

    public String getBudgetBreakdownJson() { return budgetBreakdownJson; }
    public void setBudgetBreakdownJson(String budgetBreakdownJson) { this.budgetBreakdownJson = budgetBreakdownJson; }

    public String getItineraryJson() { return itineraryJson; }
    public void setItineraryJson(String itineraryJson) { this.itineraryJson = itineraryJson; }

    public String getExternalHospitalPreference() { return externalHospitalPreference; }
    public void setExternalHospitalPreference(String externalHospitalPreference) { this.externalHospitalPreference = externalHospitalPreference; }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }
}
