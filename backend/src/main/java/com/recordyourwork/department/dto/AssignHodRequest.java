package com.recordyourwork.department.dto;

public record AssignHodRequest(
        Long hodUserId,
        String remarks,
        Boolean reassignFromPreviousDepartment
) {
}
