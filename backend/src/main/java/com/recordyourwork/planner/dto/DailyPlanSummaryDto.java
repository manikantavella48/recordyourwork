package com.recordyourwork.planner.dto;

public record DailyPlanSummaryDto(
        int totalActivities,
        int completedCount,
        int inProgressCount,
        int partiallyCompletedCount,
        int notStartedCount,
        int skippedCount,
        int totalPlannedMinutes,
        int totalActualMinutes,
        double averageCompletionPercentage
) {
}
