package com.recordyourwork.report.dto;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse.CategoryAllocationDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.TrendPointDto;
import java.time.LocalDate;
import java.util.List;

public final class ErpReportDtos {

    private ErpReportDtos() {
    }

    public record DepartmentWorkSummaryRow(
            Long departmentId,
            String departmentCode,
            String departmentName,
            Long hodUserId,
            String hodName,
            long facultyCount,
            int activityCount,
            double plannedHours,
            double actualHours,
            double completedHours,
            double pendingHours,
            double completionPercentage
    ) {
    }

    public record FacultyWorkHourSummaryDto(
            Long userId,
            String employeeId,
            String fullName,
            String email,
            String role,
            String designation,
            Long departmentId,
            String departmentCode,
            String departmentName,
            String status,
            int activityCount,
            int completedCount,
            int partiallyCompletedCount,
            int pendingCount,
            int skippedCount,
            double plannedHours,
            double actualHours,
            double completedHours,
            double pendingHours,
            double completionPercentage
    ) {
    }

    public record InstitutionReportResponse(
            ReportPeriod period,
            String periodLabel,
            LocalDate startDate,
            LocalDate endDate,
            long totalDepartments,
            long activeDepartments,
            long totalHods,
            long totalFaculty,
            int totalActivities,
            int completedCount,
            int partiallyCompletedCount,
            int pendingCount,
            int skippedCount,
            double totalPlannedHours,
            double totalActualHours,
            double completedHours,
            double partiallyCompletedHours,
            double pendingHours,
            double skippedHours,
            double overallCompletionPercentage,
            List<DepartmentWorkSummaryRow> departmentBreakdown,
            List<FacultyWorkHourSummaryDto> facultySummaries,
            List<CategoryAllocationDto> categoryBreakdown,
            List<TrendPointDto> trendPoints
    ) {
    }

    public record DepartmentWorkHourReportResponse(
            Long departmentId,
            String departmentCode,
            String departmentName,
            Long hodUserId,
            String hodName,
            long totalFaculty,
            ReportPeriod period,
            String periodLabel,
            LocalDate startDate,
            LocalDate endDate,
            double todayPlannedHours,
            double todayActualHours,
            double weeklyPlannedHours,
            double weeklyActualHours,
            double monthlyPlannedHours,
            double monthlyActualHours,
            int totalActivities,
            int completedCount,
            int partiallyCompletedCount,
            int pendingCount,
            int skippedCount,
            double totalPlannedHours,
            double totalActualHours,
            double completedHours,
            double partiallyCompletedHours,
            double pendingHours,
            double skippedHours,
            double overallCompletionPercentage,
            List<FacultyWorkHourSummaryDto> facultyBreakdown,
            List<CategoryAllocationDto> categoryBreakdown,
            List<TrendPointDto> trendPoints
    ) {
    }

    public record FacultyWorkHourReportResponse(
            Long userId,
            String employeeId,
            String fullName,
            String email,
            String role,
            String designation,
            Long departmentId,
            String departmentCode,
            String departmentName,
            ReportPeriod period,
            String periodLabel,
            LocalDate startDate,
            LocalDate endDate,
            double todayPlannedHours,
            double todayActualHours,
            double weeklyPlannedHours,
            double weeklyActualHours,
            double monthlyPlannedHours,
            double monthlyActualHours,
            int totalActivities,
            int completedCount,
            int partiallyCompletedCount,
            int pendingCount,
            int skippedCount,
            double totalPlannedHours,
            double totalActualHours,
            double completedHours,
            double partiallyCompletedHours,
            double pendingHours,
            double skippedHours,
            double overallCompletionPercentage,
            List<CategoryAllocationDto> categoryBreakdown,
            List<TrendPointDto> trendPoints,
            List<ActivityResponse> activities
    ) {
    }
}
