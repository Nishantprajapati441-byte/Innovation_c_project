package com.carejourney.dto;

import java.util.List;

/**
 * Outcome of validating proposed sightseeing dates against expected treatment &amp; admission dates.
 */
public record ScheduleValidationResult(
        boolean provisional,
        boolean hasConflicts,
        List<String> warnings,
        List<ItineraryDayDto> normalizedDays
) {}
