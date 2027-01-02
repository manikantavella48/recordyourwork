package com.recordyourwork.user.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record UserProfileResponse(
        Long userId,
        String fullName,
        String email,
        String role,
        String status,
        boolean emailVerified,
        Instant createdAt,
        String timezone,
        boolean notificationEnabled,
        LocalTime workingStart,
        LocalTime workingEnd,
        String theme,
        String language,
        String employeeId,
        String mobileNumber,
        Long departmentId,
        String departmentCode,
        String departmentName,
        String designation,
        LocalDate dateOfJoining,
        List<String> permissions
) {
}
