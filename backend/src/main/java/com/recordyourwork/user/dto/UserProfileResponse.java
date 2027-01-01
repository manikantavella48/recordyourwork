package com.recordyourwork.user.dto;

import java.time.Instant;
import java.time.LocalTime;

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
        String language
) {
}
