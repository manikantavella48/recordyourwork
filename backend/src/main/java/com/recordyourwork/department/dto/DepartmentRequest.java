package com.recordyourwork.department.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DepartmentRequest(
        @NotBlank(message = "Department code is required")
        @Size(max = 40, message = "Department code must be at most 40 characters")
        String departmentCode,
        @NotBlank(message = "Department name is required")
        @Size(max = 150, message = "Department name must be at most 150 characters")
        String departmentName,
        String description,
        Long hodUserId,
        String status
) {
}
