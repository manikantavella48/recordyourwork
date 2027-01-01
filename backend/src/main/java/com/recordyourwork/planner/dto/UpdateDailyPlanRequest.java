package com.recordyourwork.planner.dto;

public record UpdateDailyPlanRequest(
        String dailyGoal,
        String dayNotes
) {
}
