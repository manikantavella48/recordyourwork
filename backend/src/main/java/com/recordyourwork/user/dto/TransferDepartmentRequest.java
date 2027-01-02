package com.recordyourwork.user.dto;

import jakarta.validation.constraints.NotNull;

public record TransferDepartmentRequest(
        @NotNull(message = "Target departmentId is required")
        Long departmentId,
        String transferReason
) {
}
