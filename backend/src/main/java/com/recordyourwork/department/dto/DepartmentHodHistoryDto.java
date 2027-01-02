package com.recordyourwork.department.dto;

import java.time.Instant;

public record DepartmentHodHistoryDto(
        Long historyId,
        Long departmentId,
        Long hodUserId,
        String hodName,
        String hodEmail,
        Long assignedBy,
        Instant assignedFrom,
        Instant assignedTo,
        String remarks
) {
}
