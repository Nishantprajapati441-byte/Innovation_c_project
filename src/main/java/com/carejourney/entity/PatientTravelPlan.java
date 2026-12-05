package com.carejourney.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;

/**
 * Optional tourist exploration, travel schedule, indicative tourism budget,
 * and day-wise itinerary attached to a patient quote enquiry inside CareJourney.
 * Stored separately from medical treatments and never forwarded to hospitals automatically.
 */
@Entity
@Table(name = "patient_travel_plans")
public class PatientTravelPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_request_id", nullable = false, unique = true)
    private PatientRequest patientRequest;

    @Column(name = "explore_enabled", nullable = false)
    private boolean exploreEnabled = false;

    @Column(name = "primary_hospital_slug", length = 150)
    private String primaryHospitalSlug;

    @Column(name = "city_slug", length = 120)
    private String citySlug;

    @Column(name = "treatment_start_date")
    private LocalDate treatmentStartDate;

    @Column(name = "treatment_end_date")
    private LocalDate treatmentEndDate;

    @Column(name = "sightseeing_start_date")
    private LocalDate sightseeingStartDate;

    @Column(name = "sightseeing_end_date")
    private LocalDate sightseeingEndDate;

    @Column(name = "provisional_schedule", nullable = false)
    private boolean provisionalSchedule = true;

    @Column(name = "traveller_count", nullable = false)
    private Integer travellerCount = 1;

    @Column(name = "companion_count", nullable = false)
    private Integer companionCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "accommodation_tier", nullable = false, length = 20)
    private TravelTier accommodationTier = TravelTier.STANDARD;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_tier", nullable = false, length = 20)
    private TravelTier budgetTier = TravelTier.STANDARD;

    @Column(name = "selected_currency", nullable = false, length = 10)
    private String selectedCurrency = "USD";

    @Column(name = "travel_preferences", length = 1000)
    private String travelPreferences;

    @Column(name = "selected_destinations_json", length = 2000)
    private String selectedDestinationsJson;

    @Column(name = "estimated_min_inr")
    private Long estimatedMinInr;

    @Column(name = "estimated_max_inr")
    private Long estimatedMaxInr;

    @Column(name = "estimated_per_person_min_inr")
    private Long estimatedPerPersonMinInr;

    @Column(name = "estimated_per_person_max_inr")
    private Long estimatedPerPersonMaxInr;

    @Column(name = "estimated_daily_min_inr")
    private Long estimatedDailyMinInr;

    @Column(name = "estimated_daily_max_inr")
    private Long estimatedDailyMaxInr;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "budget_breakdown_json")
    private String budgetBreakdownJson;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "itinerary_json")
    private String itineraryJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public PatientRequest getPatientRequest() { return patientRequest; }
    public void setPatientRequest(PatientRequest patientRequest) { this.patientRequest = patientRequest; }

    public boolean isExploreEnabled() { return exploreEnabled; }
    public void setExploreEnabled(boolean exploreEnabled) { this.exploreEnabled = exploreEnabled; }

    public String getPrimaryHospitalSlug() { return primaryHospitalSlug; }
    public void setPrimaryHospitalSlug(String primaryHospitalSlug) { this.primaryHospitalSlug = primaryHospitalSlug; }

    public String getCitySlug() { return citySlug; }
    public void setCitySlug(String citySlug) { this.citySlug = citySlug; }

    public LocalDate getTreatmentStartDate() { return treatmentStartDate; }
    public void setTreatmentStartDate(LocalDate treatmentStartDate) { this.treatmentStartDate = treatmentStartDate; }

    public LocalDate getTreatmentEndDate() { return treatmentEndDate; }
    public void setTreatmentEndDate(LocalDate treatmentEndDate) { this.treatmentEndDate = treatmentEndDate; }

    public LocalDate getSightseeingStartDate() { return sightseeingStartDate; }
    public void setSightseeingStartDate(LocalDate sightseeingStartDate) { this.sightseeingStartDate = sightseeingStartDate; }

    public LocalDate getSightseeingEndDate() { return sightseeingEndDate; }
    public void setSightseeingEndDate(LocalDate sightseeingEndDate) { this.sightseeingEndDate = sightseeingEndDate; }

    public boolean isProvisionalSchedule() { return provisionalSchedule; }
    public void setProvisionalSchedule(boolean provisionalSchedule) { this.provisionalSchedule = provisionalSchedule; }

    public Integer getTravellerCount() { return travellerCount; }
    public void setTravellerCount(Integer travellerCount) { this.travellerCount = travellerCount; }

    public Integer getCompanionCount() { return companionCount; }
    public void setCompanionCount(Integer companionCount) { this.companionCount = companionCount; }

    public TravelTier getAccommodationTier() { return accommodationTier; }
    public void setAccommodationTier(TravelTier accommodationTier) { this.accommodationTier = accommodationTier; }

    public TravelTier getBudgetTier() { return budgetTier; }
    public void setBudgetTier(TravelTier budgetTier) { this.budgetTier = budgetTier; }

    public String getSelectedCurrency() { return selectedCurrency; }
    public void setSelectedCurrency(String selectedCurrency) { this.selectedCurrency = selectedCurrency; }

    public String getTravelPreferences() { return travelPreferences; }
    public void setTravelPreferences(String travelPreferences) { this.travelPreferences = travelPreferences; }

    public String getSelectedDestinationsJson() { return selectedDestinationsJson; }
    public void setSelectedDestinationsJson(String selectedDestinationsJson) { this.selectedDestinationsJson = selectedDestinationsJson; }

    public Long getEstimatedMinInr() { return estimatedMinInr; }
    public void setEstimatedMinInr(Long estimatedMinInr) { this.estimatedMinInr = estimatedMinInr; }

    public Long getEstimatedMaxInr() { return estimatedMaxInr; }
    public void setEstimatedMaxInr(Long estimatedMaxInr) { this.estimatedMaxInr = estimatedMaxInr; }

    public Long getEstimatedPerPersonMinInr() { return estimatedPerPersonMinInr; }
    public void setEstimatedPerPersonMinInr(Long estimatedPerPersonMinInr) { this.estimatedPerPersonMinInr = estimatedPerPersonMinInr; }

    public Long getEstimatedPerPersonMaxInr() { return estimatedPerPersonMaxInr; }
    public void setEstimatedPerPersonMaxInr(Long estimatedPerPersonMaxInr) { this.estimatedPerPersonMaxInr = estimatedPerPersonMaxInr; }

    public Long getEstimatedDailyMinInr() { return estimatedDailyMinInr; }
    public void setEstimatedDailyMinInr(Long estimatedDailyMinInr) { this.estimatedDailyMinInr = estimatedDailyMinInr; }

    public Long getEstimatedDailyMaxInr() { return estimatedDailyMaxInr; }
    public void setEstimatedDailyMaxInr(Long estimatedDailyMaxInr) { this.estimatedDailyMaxInr = estimatedDailyMaxInr; }

    public String getBudgetBreakdownJson() { return budgetBreakdownJson; }
    public void setBudgetBreakdownJson(String budgetBreakdownJson) { this.budgetBreakdownJson = budgetBreakdownJson; }

    public String getItineraryJson() { return itineraryJson; }
    public void setItineraryJson(String itineraryJson) { this.itineraryJson = itineraryJson; }
}
