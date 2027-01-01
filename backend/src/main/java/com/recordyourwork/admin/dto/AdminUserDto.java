package com.recordyourwork.admin.dto;

import java.time.Instant;

public record AdminUserDto(
        Long userId,
        String fullName,
        String email,
        String role,
        String status,
        boolean emailVerified,
        Instant createdAt
) {
}
