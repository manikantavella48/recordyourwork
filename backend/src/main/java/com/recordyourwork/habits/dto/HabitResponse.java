package com.recordyourwork.habits.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record HabitResponse(
        Long habitId,
        String habitUuid,
        String title,
        String description,
        String recurrenceRule,
        int targetCount,
        boolean active,
        int currentStreakDays,
        long totalDoneCount,
        boolean doneToday,
        List<HabitLogDto> recentLogs,
        Instant createdAt
) {
    public record HabitLogDto(
            Long habitLogId,
            LocalDate logDate,
            String status,
            String note
    ) {
    }
}
