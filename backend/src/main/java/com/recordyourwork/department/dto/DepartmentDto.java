package com.recordyourwork.department.dto;

import java.time.Instant;

public record DepartmentDto(
        Long departmentId,
        String departmentCode,
        String departmentName,
        String description,
        Long hodUserId,
        String hodName,
        String hodEmail,
        long facultyCount,
        long activityCount,
        double totalPlannedHours,
        double totalActualHours,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
}
