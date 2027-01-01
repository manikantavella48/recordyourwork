package com.recordyourwork.activity.dto;

import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.entity.Priority;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record ActivityResponse(
        Long activityId,
        String activityUuid,
        Long userId,
        Long planId,
        Long categoryId,
        String categoryName,
        String categoryColor,
        String title,
        String description,
        LocalDate activityDate,
        LocalTime startTime,
        LocalTime endTime,
        Instant startDatetime,
        Instant endDatetime,
        int plannedDurationMinutes,
        Instant actualStart,
        Instant actualEnd,
        int actualDurationMinutes,
        Instant completedAt,
        Priority priority,
        ActivityStatus status,
        BigDecimal completionPercentage,
        String remarks,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {
}
