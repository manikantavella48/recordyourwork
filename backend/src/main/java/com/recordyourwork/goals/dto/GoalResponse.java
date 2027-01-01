package com.recordyourwork.goals.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record GoalResponse(
        Long goalId,
        String goalUuid,
        String title,
        String description,
        BigDecimal targetValue,
        BigDecimal currentValue,
        double progressPercentage,
        String unit,
        String period,
        LocalDate startDate,
        LocalDate endDate,
        String status,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
