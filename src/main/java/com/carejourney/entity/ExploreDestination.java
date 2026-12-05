package com.carejourney.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

/**
 * Verified Indian tourist destination stored for CareJourney Explore India discovery.
 * Intentionally excludes fabricated live opening hours, user ratings, distances, or ticket prices.
 */
@Entity
@Table(
        name = "explore_destinations",
        indexes = {
                @Index(name = "idx_explore_city_slug", columnList = "city_slug"),
                @Index(name = "idx_explore_category", columnList = "category")
        }
)
public class ExploreDestination {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String slug;

    @Column(name = "city_slug", nullable = false, length = 120)
    private String citySlug;

    @Column(name = "gateway_cities", length = 250)
    private String gatewayCities;

    @Column(name = "city_display_en", nullable = false, length = 120)
    private String cityDisplayEn;

    @Column(name = "city_display_fr", nullable = false, length = 120)
    private String cityDisplayFr;

    @Column(name = "city_display_ar", nullable = false, length = 120)
    private String cityDisplayAr;

    @Column(name = "name_en", nullable = false, length = 180)
    private String nameEn;

    @Column(name = "name_fr", nullable = false, length = 180)
    private String nameFr;

    @Column(name = "name_ar", nullable = false, length = 180)
    private String nameAr;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private DestinationCategory category;

    @Column(name = "summary_en", nullable = false, length = 600)
    private String summaryEn;

    @Column(name = "summary_fr", nullable = false, length = 600)
    private String summaryFr;

    @Column(name = "summary_ar", nullable = false, length = 600)
    private String summaryAr;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "image_path", nullable = false, length = 255)
    private String imagePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "recovery_level", nullable = false, length = 20)
    private RecoveryLevel recoveryLevel = RecoveryLevel.LIGHT;

    @Column(name = "nearby_excursion", nullable = false)
    private boolean nearbyExcursion = false;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    public String getLocalizedName(String lang) {
        if ("fr".equalsIgnoreCase(lang)) return nameFr;
        if ("ar".equalsIgnoreCase(lang)) return nameAr;
        return nameEn;
    }

    public String getLocalizedCity(String lang) {
        if ("fr".equalsIgnoreCase(lang)) return cityDisplayFr;
        if ("ar".equalsIgnoreCase(lang)) return cityDisplayAr;
        return cityDisplayEn;
    }

    public String getLocalizedSummary(String lang) {
        if ("fr".equalsIgnoreCase(lang)) return summaryFr;
        if ("ar".equalsIgnoreCase(lang)) return summaryAr;
        return summaryEn;
    }

    public boolean matchesGateway(String hospitalCitySlug) {
        if (hospitalCitySlug == null || hospitalCitySlug.isBlank()) {
            return true;
        }
        String norm = hospitalCitySlug.trim().toLowerCase();
        if (citySlug != null && citySlug.equalsIgnoreCase(norm)) {
            return true;
        }
        if (gatewayCities == null || gatewayCities.isBlank()) {
            return false;
        }
        for (String token : gatewayCities.split(",")) {
            if (token.trim().equalsIgnoreCase(norm)) {
                return true;
            }
        }
        return false;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getCitySlug() { return citySlug; }
    public void setCitySlug(String citySlug) { this.citySlug = citySlug; }

    public String getGatewayCities() { return gatewayCities; }
    public void setGatewayCities(String gatewayCities) { this.gatewayCities = gatewayCities; }

    public String getCityDisplayEn() { return cityDisplayEn; }
    public void setCityDisplayEn(String cityDisplayEn) { this.cityDisplayEn = cityDisplayEn; }

    public String getCityDisplayFr() { return cityDisplayFr; }
    public void setCityDisplayFr(String cityDisplayFr) { this.cityDisplayFr = cityDisplayFr; }

    public String getCityDisplayAr() { return cityDisplayAr; }
    public void setCityDisplayAr(String cityDisplayAr) { this.cityDisplayAr = cityDisplayAr; }

    public String getNameEn() { return nameEn; }
    public void setNameEn(String nameEn) { this.nameEn = nameEn; }

    public String getNameFr() { return nameFr; }
    public void setNameFr(String nameFr) { this.nameFr = nameFr; }

    public String getNameAr() { return nameAr; }
    public void setNameAr(String nameAr) { this.nameAr = nameAr; }

    public DestinationCategory getCategory() { return category; }
    public void setCategory(DestinationCategory category) { this.category = category; }

    public String getSummaryEn() { return summaryEn; }
    public void setSummaryEn(String summaryEn) { this.summaryEn = summaryEn; }

    public String getSummaryFr() { return summaryFr; }
    public void setSummaryFr(String summaryFr) { this.summaryFr = summaryFr; }

    public String getSummaryAr() { return summaryAr; }
    public void setSummaryAr(String summaryAr) { this.summaryAr = summaryAr; }

    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }

    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }

    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }

    public RecoveryLevel getRecoveryLevel() { return recoveryLevel; }
    public void setRecoveryLevel(RecoveryLevel recoveryLevel) { this.recoveryLevel = recoveryLevel; }

    public boolean isNearbyExcursion() { return nearbyExcursion; }
    public void setNearbyExcursion(boolean nearbyExcursion) { this.nearbyExcursion = nearbyExcursion; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
