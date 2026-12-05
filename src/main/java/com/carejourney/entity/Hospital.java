package com.carejourney.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Core Hospital entity with auto-computed category (Premium/Standard/Value)
 * and relationships to city, treatments, doctors, facilities, languages, and photos.
 */
@Entity
@Table(
        name = "hospitals",
        indexes = {
                @Index(name = "idx_hospitals_city_status", columnList = "city_id, status"),
                @Index(name = "idx_hospitals_status", columnList = "status")
        }
)
public class Hospital {

    public static final String SOURCE_CAREJOURNEY = "CAREJOURNEY";
    public static final String SOURCE_SAMPLE = "SAMPLE";
    public static final String SOURCE_DEMO = "DEMO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, unique = true, length = 200)
    private String slug;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "city_id", nullable = false)
    private City city;

    @Column(nullable = false, length = 500)
    private String address;

    @Column(name = "formatted_address", length = 500)
    private String formattedAddress;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "map_url", length = 500)
    private String mapUrl;

    @Column(name = "established_year")
    private Integer establishedYear;

    @Column(length = 4000)
    private String description = "";

    @Column(name = "nabh_accredited", nullable = false)
    private boolean nabhAccredited;

    @Column(name = "jci_accredited", nullable = false)
    private boolean jciAccredited;

    @Column(nullable = false, precision = 3, scale = 2)
    private BigDecimal rating = BigDecimal.valueOf(4.0);

    @Column(nullable = false)
    private Integer beds = 100;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HospitalStatus status = HospitalStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HospitalCategory category = HospitalCategory.VALUE;

    @Column(name = "desk_contact_name", length = 120)
    private String deskContactName;

    @Column(name = "desk_email", length = 160)
    private String deskEmail;

    @Column(name = "desk_whatsapp", length = 40)
    private String deskWhatsapp;

    @Column(name = "airport_distance_km", precision = 6, scale = 2)
    private BigDecimal airportDistanceKm;

    @Column(name = "sample_data", nullable = false)
    private boolean sampleData = false;

    @Column(name = "locality", length = 160)
    private String locality;

    @Column(name = "data_source", length = 30)
    private String dataSource = SOURCE_CAREJOURNEY;

    @Column(name = "metrics_verified")
    private Boolean metricsVerified = Boolean.TRUE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "hospital", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<HospitalTreatment> treatments = new ArrayList<>();

    @OneToMany(mappedBy = "hospital", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Doctor> doctors = new ArrayList<>();

    @ManyToMany
    @JoinTable(
            name = "hospital_facilities",
            joinColumns = @JoinColumn(name = "hospital_id"),
            inverseJoinColumns = @JoinColumn(name = "facility_id")
    )
    private Set<Facility> facilities = new LinkedHashSet<>();

    @OneToMany(mappedBy = "hospital", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<HospitalLanguage> languages = new ArrayList<>();

    @OneToMany(mappedBy = "hospital", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<HospitalPhoto> photos = new ArrayList<>();

    /**
     * Auto-assigns category according to strict business rules:
     * Premium = JCI accredited;
     * Standard = NABH accredited and rating >= 4.5;
     * Value = everything else.
     */
    public static HospitalCategory computeCategory(boolean jci, boolean nabh, BigDecimal rating) {
        if (jci) {
            return HospitalCategory.PREMIUM;
        }
        if (nabh && rating != null && rating.compareTo(new BigDecimal("4.5")) >= 0) {
            return HospitalCategory.STANDARD;
        }
        return HospitalCategory.VALUE;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        this.category = computeCategory(jciAccredited, nabhAccredited, rating);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
        this.category = computeCategory(jciAccredited, nabhAccredited, rating);
    }

    public HospitalCategory getCategory() {
        return computeCategory(jciAccredited, nabhAccredited, rating);
    }

    public List<String> getAccreditations() {
        List<String> list = new ArrayList<>();
        if (jciAccredited) {
            list.add("JCI");
        }
        if (nabhAccredited) {
            list.add("NABH");
        }
        return list;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public City getCity() {
        return city;
    }

    public void setCity(City city) {
        this.city = city;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getFormattedAddress() {
        return formattedAddress;
    }

    public void setFormattedAddress(String formattedAddress) {
        this.formattedAddress = formattedAddress;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public void setLatitude(BigDecimal latitude) {
        this.latitude = latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public void setLongitude(BigDecimal longitude) {
        this.longitude = longitude;
    }

    public String getMapUrl() {
        return mapUrl;
    }

    public void setMapUrl(String mapUrl) {
        this.mapUrl = mapUrl;
    }

    public Integer getEstablishedYear() {
        return establishedYear;
    }

    public void setEstablishedYear(Integer establishedYear) {
        this.establishedYear = establishedYear;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isNabhAccredited() {
        return nabhAccredited;
    }

    public void setNabhAccredited(boolean nabhAccredited) {
        this.nabhAccredited = nabhAccredited;
        this.category = computeCategory(jciAccredited, nabhAccredited, rating);
    }

    public boolean isJciAccredited() {
        return jciAccredited;
    }

    public void setJciAccredited(boolean jciAccredited) {
        this.jciAccredited = jciAccredited;
        this.category = computeCategory(jciAccredited, nabhAccredited, rating);
    }

    public BigDecimal getRating() {
        return rating;
    }

    public void setRating(BigDecimal rating) {
        this.rating = rating;
        this.category = computeCategory(jciAccredited, nabhAccredited, rating);
    }

    public Integer getBeds() {
        return beds;
    }

    public void setBeds(Integer beds) {
        this.beds = beds;
    }

    public HospitalStatus getStatus() {
        return status;
    }

    public void setStatus(HospitalStatus status) {
        this.status = status;
    }

    public String getDeskContactName() {
        return deskContactName;
    }

    public void setDeskContactName(String deskContactName) {
        this.deskContactName = deskContactName;
    }

    public String getDeskEmail() {
        return deskEmail;
    }

    public void setDeskEmail(String deskEmail) {
        this.deskEmail = deskEmail;
    }

    public String getDeskWhatsapp() {
        return deskWhatsapp;
    }

    public void setDeskWhatsapp(String deskWhatsapp) {
        this.deskWhatsapp = deskWhatsapp;
    }

    public BigDecimal getAirportDistanceKm() {
        return airportDistanceKm;
    }

    public void setAirportDistanceKm(BigDecimal airportDistanceKm) {
        this.airportDistanceKm = airportDistanceKm;
    }

    public boolean isSampleData() {
        return sampleData;
    }

    public void setSampleData(boolean sampleData) {
        this.sampleData = sampleData;
    }

    public String getLocality() {
        return locality;
    }

    public void setLocality(String locality) {
        this.locality = locality;
    }

    public String getDataSource() {
        return dataSource != null && !dataSource.isBlank() ? dataSource : SOURCE_CAREJOURNEY;
    }

    public void setDataSource(String dataSource) {
        this.dataSource = (dataSource != null && !dataSource.isBlank()) ? dataSource : SOURCE_CAREJOURNEY;
    }

    public boolean isMetricsVerified() {
        return !Boolean.FALSE.equals(metricsVerified);
    }

    public void setMetricsVerified(Boolean metricsVerified) {
        this.metricsVerified = metricsVerified != null ? metricsVerified : Boolean.TRUE;
    }

    public boolean isDemoData() {
        return SOURCE_DEMO.equalsIgnoreCase(getDataSource());
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public List<HospitalTreatment> getTreatments() {
        return treatments;
    }

    public void setTreatments(List<HospitalTreatment> treatments) {
        this.treatments = treatments;
    }

    public List<Doctor> getDoctors() {
        return doctors;
    }

    public void setDoctors(List<Doctor> doctors) {
        this.doctors = doctors;
    }

    public Set<Facility> getFacilities() {
        return facilities;
    }

    public void setFacilities(Set<Facility> facilities) {
        this.facilities = facilities;
    }

    public List<HospitalLanguage> getLanguages() {
        return languages;
    }

    public void setLanguages(List<HospitalLanguage> languages) {
        this.languages = languages;
    }

    public List<HospitalPhoto> getPhotos() {
        return photos;
    }

    public void setPhotos(List<HospitalPhoto> photos) {
        this.photos = photos;
    }
}
