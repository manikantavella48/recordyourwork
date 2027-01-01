package com.recordyourwork.calendar.dto;

import java.time.LocalDate;
import java.util.List;

public record CalendarRangeResponse(
        String viewType,
        String timezone,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate today,
        List<CalendarDaySummaryDto> days
) {
}
