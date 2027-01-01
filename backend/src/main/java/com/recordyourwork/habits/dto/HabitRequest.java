package com.recordyourwork.habits.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HabitRequest(
        @NotBlank(message = "Habit title is required")
        @Size(max = 200)
        String title,
        String description,
        @Size(max = 40)
        String recurrenceRule,
        @Min(1)
        Integer targetCount,
        Boolean active
) {
}
