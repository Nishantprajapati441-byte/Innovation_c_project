package com.carejourney.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Represents a medical procedure or treatment offered by partner hospitals,
 * grouped by TreatmentCategory and localized in English, French, and Arabic.
 */
@Entity
@Table(name = "treatments")
public class Treatment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, unique = true, length = 160)
    private String slug;

    @Column(name = "name_fr", nullable = false, length = 160)
    private String nameFr;

    @Column(name = "name_ar", nullable = false, length = 160)
    private String nameAr;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "category", length = 40)
    private TreatmentCategory category = TreatmentCategory.ORTHOPEDIC;

    public String getLocalizedName(String lang) {
        if ("fr".equalsIgnoreCase(lang)) {
            return nameFr;
        }
        if ("ar".equalsIgnoreCase(lang)) {
            return nameAr;
        }
        return name;
    }

    public boolean isTransplant() {
        return category == TreatmentCategory.TRANSPLANTS;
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

    public String getNameFr() {
        return nameFr;
    }

    public void setNameFr(String nameFr) {
        this.nameFr = nameFr;
    }

    public String getNameAr() {
        return nameAr;
    }

    public void setNameAr(String nameAr) {
        this.nameAr = nameAr;
    }

    public TreatmentCategory getCategory() {
        return category != null ? category : TreatmentCategory.ORTHOPEDIC;
    }

    public void setCategory(TreatmentCategory category) {
        this.category = category;
    }
}
