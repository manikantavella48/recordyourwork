package com.recordyourwork.activity.dto;

import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.entity.Priority;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record ActivityRequest(
        @Size(max = 36)
        String activityUuid,

        @NotBlank(message = "Activity title is required")
        @Size(max = 200, message = "Activity title must not exceed 200 characters")
        String title,

        String description,

        @NotNull(message = "Activity date is required")
        LocalDate activityDate,

        @NotNull(message = "Start time is required")
        LocalTime startTime,

        @NotNull(message = "End time is required")
        LocalTime endTime,

        Long categoryId,

        Priority priority,

        ActivityStatus status,

        @DecimalMin(value = "0.00", message = "Completion percentage must be between 0 and 100")
        @DecimalMax(value = "100.00", message = "Completion percentage must be between 0 and 100")
        BigDecimal completionPercentage,

        Instant actualStart,

        Instant actualEnd,

        String remarks,

        Long version,

        String clientOperationId
) {
}
