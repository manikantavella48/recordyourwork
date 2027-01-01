package com.recordyourwork.calendar.dto;

import java.time.LocalDate;

public record CalendarDaySummaryDto(
        LocalDate date,
        String dayOfWeek,
        int totalActivities,
        int completedCount,
        int inProgressCount,
        int partiallyCompletedCount,
        int notStartedCount,
        int skippedCount,
        int plannedMinutes,
        int actualMinutes,
        double completionPercentage,
        boolean today,
        boolean inCurrentMonth
) {
}
