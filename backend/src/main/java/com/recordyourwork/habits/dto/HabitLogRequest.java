package com.recordyourwork.habits.dto;

import java.time.LocalDate;

public record HabitLogRequest(
        LocalDate logDate,
        String status,
        String note
) {
}
