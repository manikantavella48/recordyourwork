package com.recordyourwork.calendar.dto;

import java.time.Instant;
import java.time.LocalTime;

public record HourlySlotDto(
        int slotIndex,
        int hourOfDay,
        String label,
        LocalTime startTime,
        LocalTime endTime,
        Instant startInstant,
        Instant endInstant,
        int durationMinutes,
        boolean currentHour
) {
}
