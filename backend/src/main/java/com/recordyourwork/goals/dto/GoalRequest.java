package com.recordyourwork.goals.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record GoalRequest(
        @NotBlank(message = "Goal title is required")
        @Size(max = 200)
        String title,
        String description,
        @NotNull(message = "Target value is required")
        @DecimalMin(value = "0.01", message = "Target value must be positive")
        BigDecimal targetValue,
        @DecimalMin(value = "0.00", message = "Current value cannot be negative")
        BigDecimal currentValue,
        @Size(max = 40)
        String unit,
        @Size(max = 30)
        String period,
        @NotNull(message = "Start date is required")
        LocalDate startDate,
        @NotNull(message = "End date is required")
        LocalDate endDate,
        String status
) {
}
