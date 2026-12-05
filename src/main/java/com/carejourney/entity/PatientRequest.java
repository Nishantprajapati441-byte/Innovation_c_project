package com.carejourney.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Medical quote & travel assistance request submitted by an international patient.
 */
@Entity
@Table(
        name = "patient_requests",
        indexes = {
                @Index(name = "idx_patient_requests_status", columnList = "status"),
                @Index(name = "idx_patient_requests_created_at", columnList = "created_at")
        }
)
public class PatientRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false, length = 140)
    private String name;

    @Column(nullable = false, length = 180)
    private String contact;

    @Column(nullable = false, length = 100)
    private String country;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Region region;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "treatment_id")
    private Treatment treatment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hospital_id")
    private Hospital hospital;

    @Column(nullable = false)
    private Integer days = 7;

    @Column(length = 2000)
    private String addons;

    @Column(length = 2000)
    private String notes;

    @Column(name = "report_path", length = 300)
    private String reportPath;

    @Column(nullable = false, length = 10)
    private String currency = "USD";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status = RequestStatus.NEW;

    @Column(name = "admin_notes", length = 2000)
    private String adminNotes;

    @Column(name = "last_edited_at")
    private LocalDateTime lastEditedAt;

    @Column(name = "last_edited_by", length = 160)
    private String lastEditedBy;

    @Column(name = "external_hospital_preference", length = 400)
    private String externalHospitalPreference;

    @OneToMany(mappedBy = "patientRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("preferenceOrder ASC")
    private List<PatientRequestHospital> preferredHospitals = new ArrayList<>();

    @OneToOne(mappedBy = "patientRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    private PatientTravelPlan travelPlan;

    public String getOrderedHospitalSummary() {
        if (preferredHospitals != null && !preferredHospitals.isEmpty()) {
            return preferredHospitals.stream()
                    .map(ph -> ph.getPreferenceOrder() + ". " + ph.getHospital().getName())
                    .collect(Collectors.joining("; "));
        }
        return hospital != null ? hospital.getName() : "";
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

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

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public Region getRegion() {
        return region;
    }

    public void setRegion(Region region) {
        this.region = region;
    }

    public Treatment getTreatment() {
        return treatment;
    }

    public void setTreatment(Treatment treatment) {
        this.treatment = treatment;
    }

    public Hospital getHospital() {
        return hospital;
    }

    public void setHospital(Hospital hospital) {
        this.hospital = hospital;
    }

    public Integer getDays() {
        return days;
    }

    public void setDays(Integer days) {
        this.days = days;
    }

    public String getAddons() {
        return addons;
    }

    public void setAddons(String addons) {
        this.addons = addons;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getReportPath() {
        return reportPath;
    }

    public void setReportPath(String reportPath) {
        this.reportPath = reportPath;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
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

    public LocalDateTime getLastEditedAt() {
        return lastEditedAt;
    }

    public void setLastEditedAt(LocalDateTime lastEditedAt) {
        this.lastEditedAt = lastEditedAt;
    }

    public String getLastEditedBy() {
        return lastEditedBy;
    }

    public void setLastEditedBy(String lastEditedBy) {
        this.lastEditedBy = lastEditedBy;
    }

    public String getExternalHospitalPreference() {
        return externalHospitalPreference;
    }

    public void setExternalHospitalPreference(String externalHospitalPreference) {
        this.externalHospitalPreference = externalHospitalPreference;
    }

    public List<PatientRequestHospital> getPreferredHospitals() {
        return preferredHospitals;
    }

    public void setPreferredHospitals(List<PatientRequestHospital> preferredHospitals) {
        this.preferredHospitals = preferredHospitals != null ? preferredHospitals : new ArrayList<>();
    }

    public PatientTravelPlan getTravelPlan() {
        return travelPlan;
    }

    public void setTravelPlan(PatientTravelPlan travelPlan) {
        this.travelPlan = travelPlan;
        if (travelPlan != null) {
            travelPlan.setPatientRequest(this);
        }
    }
}
