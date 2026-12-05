package com.carejourney.entity;

/**
 * Indicative travel & accommodation comfort tiers for CareJourney Explore India budget planning.
 */
public enum TravelTier {
    BUDGET("Budget Travel", "Voyage économique", "سفر اقتصادي"),
    STANDARD("Standard Travel", "Voyage standard", "سفر قياسي"),
    PREMIUM("Premium Travel", "Voyage premium", "سفر بريميوم");

    private final String labelEn;
    private final String labelFr;
    private final String labelAr;

    TravelTier(String labelEn, String labelFr, String labelAr) {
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

    public static TravelTier fromName(String raw) {
        if (raw == null || raw.isBlank()) {
            return STANDARD;
        }
        for (TravelTier tier : values()) {
            if (tier.name().equalsIgnoreCase(raw.trim())) {
                return tier;
            }
        }
        return STANDARD;
    }
}
