package com.recordyourwork.planner.dto;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.calendar.dto.HourlySlotDto;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DailyPlanResponse(
        LocalDate date,
        String dayOfWeek,
        String timezone,
        boolean today,
        boolean historical,
        boolean future,
        Instant serverUtcNow,
        String dailyGoal,
        String dayNotes,
        DailyPlanSummaryDto summary,
        List<HourlySlotDto> hourlySlots,
        List<ActivityResponse> activities
) {
}
