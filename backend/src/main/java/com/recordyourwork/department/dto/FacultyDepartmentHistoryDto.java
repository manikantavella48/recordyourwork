package com.recordyourwork.department.dto;

import java.time.Instant;

public record FacultyDepartmentHistoryDto(
        Long historyId,
        Long userId,
        Long departmentId,
        String departmentCode,
        String departmentName,
        Long assignedBy,
        Instant assignedFrom,
        Instant assignedTo,
        String transferReason
) {
}
