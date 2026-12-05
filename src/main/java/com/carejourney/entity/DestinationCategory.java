package com.carejourney.entity;

/**
 * Categories for verified Indian tourist destinations shown in CareJourney Explore India.
 */
public enum DestinationCategory {
    HISTORICAL_MONUMENT("Historical Monument", "Monument historique", "معلم تاريخي"),
    CULTURAL("Cultural Destination", "Site culturel", "وجهة ثقافية"),
    NATURE_SCENIC("Nature & Scenic", "Nature & Paysage", "طبيعة ومناظر خلابة"),
    SHOPPING_LOCAL("Shopping & Local Experience", "Shopping & Expérience locale", "تسوق وتجربة محلية"),
    NEARBY_EXCURSION("Nearby Excursion", "Excursion à proximité", "رحلة قريبة");

    private final String labelEn;
    private final String labelFr;
    private final String labelAr;

    DestinationCategory(String labelEn, String labelFr, String labelAr) {
        this.labelEn = labelEn;
        this.labelFr = labelFr;
        this.labelAr = labelAr;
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

    public String getLabelEn() {
        return labelEn;
    }
}
