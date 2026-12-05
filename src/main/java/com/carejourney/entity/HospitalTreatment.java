package com.carejourney.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Join entity linking a Hospital to a Treatment with optional INR min/max range,
 * price-on-request flag, source note, sample flag, stay/recovery days, and update timestamp.
 */
@Entity
@Table(
        name = "hospital_treatments",
        uniqueConstraints = @UniqueConstraint(columnNames = {"hospital_id", "treatment_id"})
)
public class HospitalTreatment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hospital_id", nullable = false)
    private Hospital hospital;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "treatment_id", nullable = false)
    private Treatment treatment;

    @Column(name = "price_inr")
    private Integer priceInr;

    @Column(name = "price_max_inr")
    private Integer priceMaxInr;

    @Column(name = "price_on_request", nullable = false)
    private boolean priceOnRequest = false;

    @Column(name = "source_note", length = 255)
    private String sourceNote;

    @Column(name = "sample_price", nullable = false)
    private boolean samplePrice = false;

    @Column(name = "last_updated_at")
    private LocalDateTime lastUpdatedAt;

    @Column(name = "stay_days", nullable = false)
    private Integer stayDays = 3;

    @Column(name = "recovery_days", nullable = false)
    private Integer recoveryDays = 7;

    @PrePersist
    @PreUpdate
    protected void touchUpdatedAt() {
        if (this.lastUpdatedAt == null) {
            this.lastUpdatedAt = LocalDateTime.now();
        }
    }

    public boolean isStale() {
        return lastUpdatedAt != null && lastUpdatedAt.isBefore(LocalDateTime.now().minusDays(90));
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Hospital getHospital() {
        return hospital;
    }

    public void setHospital(Hospital hospital) {
        this.hospital = hospital;
    }

    public Treatment getTreatment() {
        return treatment;
    }

    public void setTreatment(Treatment treatment) {
        this.treatment = treatment;
    }

    public Integer getPriceInr() {
        return priceInr;
    }

    public void setPriceInr(Integer priceInr) {
        this.priceInr = priceInr;
    }

    public Integer getPriceMaxInr() {
        return priceMaxInr;
    }

    public void setPriceMaxInr(Integer priceMaxInr) {
        this.priceMaxInr = priceMaxInr;
    }

    public boolean isPriceOnRequest() {
        return priceOnRequest;
    }

    public void setPriceOnRequest(boolean priceOnRequest) {
        this.priceOnRequest = priceOnRequest;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public void setSourceNote(String sourceNote) {
        this.sourceNote = sourceNote;
    }

    public boolean isSamplePrice() {
        return samplePrice;
    }

    public void setSamplePrice(boolean samplePrice) {
        this.samplePrice = samplePrice;
    }

    public LocalDateTime getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    public void setLastUpdatedAt(LocalDateTime lastUpdatedAt) {
        this.lastUpdatedAt = lastUpdatedAt;
    }

    public Integer getStayDays() {
        return stayDays;
    }

    public void setStayDays(Integer stayDays) {
        this.stayDays = stayDays;
    }

    public Integer getRecoveryDays() {
        return recoveryDays;
    }

    public void setRecoveryDays(Integer recoveryDays) {
        this.recoveryDays = recoveryDays;
    }
}
