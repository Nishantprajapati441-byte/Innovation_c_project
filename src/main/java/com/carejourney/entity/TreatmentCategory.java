package com.carejourney.entity;

/**
 * Grouping categories for medical treatments across public filters,
 * the treatments directory, and the admin hospital wizard.
 */
public enum TreatmentCategory {
    TRANSPLANTS("Transplants", "Greffes", "زراعة الأعضاء"),
    CARDIAC("Cardiac", "Cardiaque", "جراحة القلب"),
    ORTHOPEDIC("Orthopedic", "Orthopédie", "جراحة العظام"),
    ONCOLOGY("Oncology", "Oncologie", "الأورام"),
    NEUROLOGY("Neurology and others", "Neurologie et autres", "الأعصاب وغيرها"),
    FERTILITY("Fertility", "Fertilité", "الخصوبة"),
    EYE("Eye", "Ophtalmologie", "طب العيون"),
    DENTAL("Dental", "Dentaire", "طب الأسنان"),
    COSMETIC("Cosmetic", "Esthétique", "جراحة التجميل"),
    BARIATRIC_GENERAL("Bariatric and general", "Bariatrique et générale", "السمنة والجراحة العامة"),
    WELLNESS("Wellness", "Bien-être", "العافية والأيورفيدا");

    private final String labelEn;
    private final String labelFr;
    private final String labelAr;

    TreatmentCategory(String labelEn, String labelFr, String labelAr) {
        this.labelEn = labelEn;
        this.labelFr = labelFr;
        this.labelAr = labelAr;
    }

    public String getLabelEn() {
        return labelEn;
    }

    public String getLocalizedLabel(String lang) {
        if ("fr".equalsIgnoreCase(lang)) {
            return labelFr;
        }
        if ("ar".equalsIgnoreCase(lang)) {
            return labelAr;
        }
        return labelEn;
    }
}
