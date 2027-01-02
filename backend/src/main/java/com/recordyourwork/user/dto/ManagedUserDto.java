package com.recordyourwork.user.dto;

import java.time.Instant;
import java.time.LocalDate;

public record ManagedUserDto(
        Long userId,
        String employeeId,
        String fullName,
        String email,
        String mobileNumber,
        String role,
        Long departmentId,
        String departmentCode,
        String departmentName,
        String designation,
        LocalDate dateOfJoining,
        String status,
        boolean emailVerified,
        Instant createdAt,
        Instant updatedAt
) {
}
