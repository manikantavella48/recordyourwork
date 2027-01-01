package com.recordyourwork.admin.dto;

import java.time.Instant;

public record AdminOverviewResponse(
        long totalUsers,
        long activeUsers,
        long totalActivities,
        long totalNotifications,
        long totalSyncEvents,
        Instant serverUtcNow
) {
}
