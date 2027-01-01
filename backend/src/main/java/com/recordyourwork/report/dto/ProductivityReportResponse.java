package com.recordyourwork.report.dto;

import java.time.LocalDate;
import java.util.List;

public record ProductivityReportResponse(
        ReportPeriod period,
        String periodLabel,
        String timezone,
        LocalDate startDate,
        LocalDate endDate,
        int totalActivities,
        int completedCount,
        int partiallyCompletedCount,
        int pendingCount,
        int skippedCount,
        double plannedHours,
        double completedHours,
        double partiallyCompletedHours,
        double pendingHours,
        double skippedHours,
        double actualProductiveHours,
        double overallCompletionPercentage,
        List<CategoryAllocationDto> categoryBreakdown,
        List<TrendPointDto> trendPoints,
        PeriodComparisonDto previousPeriodComparison
) {
    public record CategoryAllocationDto(
            String categoryName,
            String colorCode,
            int activityCount,
            double plannedHours,
            double completedHours,
            double actualProductiveHours,
            double completionPercentage
    ) {
    }

    public record TrendPointDto(
            String label,
            LocalDate startDate,
            LocalDate endDate,
            double plannedHours,
            double completedHours,
            double actualProductiveHours,
            double completionPercentage
    ) {
    }

    public record PeriodComparisonDto(
            String previousLabel,
            LocalDate previousStartDate,
            LocalDate previousEndDate,
            double previousCompletionPercentage,
            double completionDeltaPercentage,
            double previousPlannedHours,
            double previousCompletedHours,
            double completedHoursDelta
    ) {
    }
}
