package com.carejourney.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Indicative average treatment cost (in USD) in a visitor's home region,
 * used for cost-comparison savings charts against India prices.
 */
@Entity
@Table(
        name = "home_costs",
        uniqueConstraints = @UniqueConstraint(columnNames = {"treatment_id", "region"})
)
public class HomeCost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "treatment_id", nullable = false)
    private Treatment treatment;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Region region;

    @Column(name = "cost_usd", nullable = false)
    private Integer costUsd;

    @Column(name = "sample_data")
    private Boolean sampleData = true;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Treatment getTreatment() {
        return treatment;
    }

    public void setTreatment(Treatment treatment) {
        this.treatment = treatment;
    }

    public Region getRegion() {
        return region;
    }

    public void setRegion(Region region) {
        this.region = region;
    }

    public Integer getCostUsd() {
        return costUsd;
    }

    public void setCostUsd(Integer costUsd) {
        this.costUsd = costUsd;
    }

    public boolean isSampleData() {
        return Boolean.TRUE.equals(sampleData);
    }

    public void setSampleData(boolean sampleData) {
        this.sampleData = sampleData;
    }
}
