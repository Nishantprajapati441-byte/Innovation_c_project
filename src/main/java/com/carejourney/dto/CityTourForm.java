package com.carejourney.dto;

import com.carejourney.entity.RecoveryLevel;
import com.carejourney.entity.TourType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Bean-validated form DTO for adding or editing a CityTour from /admin/tours or /admin/cities/{id}.
 */
public class CityTourForm {

    private Long id;

    @NotNull(message = "Please select a city.")
    private Long cityId;

    @NotBlank(message = "Tour name is required.")
    @Size(max = 180, message = "Tour name cannot exceed 180 characters.")
    private String name;

    @NotNull(message = "Tour type is required.")
    private TourType type = TourType.IN_CITY;

    @NotNull(message = "Recovery level is required.")
    private RecoveryLevel recoveryLevel = RecoveryLevel.LIGHT;

    @NotNull(message = "Price (INR) is required.")
    @Min(value = 0, message = "Price (INR) cannot be negative.")
    private Integer priceInr = 2500;

    @Size(max = 500, message = "Short description cannot exceed 500 characters.")
    private String description;

    @Size(max = 80, message = "Duration cannot exceed 80 characters.")
    private String duration;

    private boolean active = true;

    private boolean companionFriendly = true;

    private String returnTo;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getCityId() {
        return cityId;
    }

    public void setCityId(Long cityId) {
        this.cityId = cityId;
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
        return active;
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

    public String getReturnTo() {
        return returnTo;
    }

    public void setReturnTo(String returnTo) {
        this.returnTo = returnTo;
    }
}
