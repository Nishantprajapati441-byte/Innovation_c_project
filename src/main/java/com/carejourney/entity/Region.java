package com.carejourney.entity;

/**
 * Supported visitor source regions driving language, default currency,
 * home-country cost comparisons, and highlighted hospital facilities.
 */
public enum Region {
    AFRICA("africa"),
    MIDDLE_EAST("middle_east"),
    WEST("west"),
    SOUTH_ASIA("south_asia"),
    OTHER("other");

    private final String code;

    Region(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static Region fromCode(String code) {
        if (code == null) {
            return WEST;
        }
        for (Region r : values()) {
            if (r.code.equalsIgnoreCase(code) || r.name().equalsIgnoreCase(code)) {
                return r;
            }
        }
        return OTHER;
    }
}
