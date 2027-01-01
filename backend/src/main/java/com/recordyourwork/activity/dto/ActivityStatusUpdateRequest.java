package com.recordyourwork.activity.dto;

import com.recordyourwork.activity.entity.ActivityStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

public record ActivityStatusUpdateRequest(
        @NotNull(message = "Status is required")
        ActivityStatus status,

        @DecimalMin(value = "0.00", message = "Completion percentage must be between 0 and 100")
        @DecimalMax(value = "100.00", message = "Completion percentage must be between 0 and 100")
        BigDecimal completionPercentage,

        Instant actualStart,

        Instant actualEnd,

        String remarks,

        @NotNull(message = "Version is required for optimistic locking")
        Long version
) {
}
