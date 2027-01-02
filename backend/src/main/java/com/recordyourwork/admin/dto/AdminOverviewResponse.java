package com.recordyourwork.admin.dto;

import java.time.Instant;

public record AdminOverviewResponse(
        long totalUsers,
        long activeUsers,
        long totalActivities,
        long totalNotifications,
        long totalSyncLogs,
        Instant generatedAt,
        long totalDepartments,
        long activeDepartments,
        long totalHods,
        long totalFaculty,
        double totalPlannedHours,
        double totalActualHours
) {
}
