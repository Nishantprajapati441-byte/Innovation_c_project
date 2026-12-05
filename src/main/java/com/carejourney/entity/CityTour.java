package com.carejourney.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Sightseeing or leisure tour available in or near a medical destination city,
 * tagged with recovery suitability level (Light, Moderate, Active).
 */
@Entity
@Table(name = "city_tours")
public class CityTour {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "city_id", nullable = false)
    private City city;

    @Column(nullable = false, length = 180)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TourType type = TourType.IN_CITY;

    @Enumerated(EnumType.STRING)
    @Column(name = "recovery_level", nullable = false, length = 20)
    private RecoveryLevel recoveryLevel = RecoveryLevel.LIGHT;

    @Column(name = "price_inr", nullable = false)
    private Integer priceInr;

    @Column(length = 500)
    private String description;

    @Column(length = 80)
    private String duration;

    @Column(name = "active")
    private Boolean active = Boolean.TRUE;

    @Column(name = "companion_friendly", nullable = false)
    private boolean companionFriendly = true;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public City getCity() {
        return city;
    }

    public void setCity(City city) {
        this.city = city;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public TourType getType() {
        return type;
    }

    public void setType(TourType type) {
        this.type = type;
    }

    public RecoveryLevel getRecoveryLevel() {
        return recoveryLevel;
    }

    public void setRecoveryLevel(RecoveryLevel recoveryLevel) {
        this.recoveryLevel = recoveryLevel;
    }

    public Integer getPriceInr() {
        return priceInr;
    }

    public void setPriceInr(Integer priceInr) {
        this.priceInr = priceInr;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

    public boolean isActive() {
        return !Boolean.FALSE.equals(active);
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isCompanionFriendly() {
        return companionFriendly;
    }

    public void setCompanionFriendly(boolean companionFriendly) {
        this.companionFriendly = companionFriendly;
    }
}
