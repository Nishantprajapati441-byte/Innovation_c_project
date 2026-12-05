package com.carejourney.entity;

/**
 * Auto-assigned hospital tier based on accreditation and rating.
 * Never chosen manually.
 */
public enum HospitalCategory {
    PREMIUM("Premium"),
    STANDARD("Standard"),
    VALUE("Value");

    private final String label;

    HospitalCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
