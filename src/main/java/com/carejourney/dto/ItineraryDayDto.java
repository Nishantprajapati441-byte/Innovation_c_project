package com.carejourney.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Represents a single day in the patient's optional day-wise travel plan.
 * Sightseeing days are strictly optional and excluded from medical admission dates.
 */
public record ItineraryDayDto(
        int dayNumber,
        LocalDate date,
        String dayType,
        String title,
        List<String> destinationSlugs,
        String accommodationNote,
        String approximateDuration,
        Long dailySpendMinInr,
        Long dailySpendMaxInr,
        String notes,
        boolean medicallyRestricted
) {}
