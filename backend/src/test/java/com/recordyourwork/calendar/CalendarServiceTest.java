package com.recordyourwork.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.recordyourwork.calendar.dto.HourlySlotDto;
import com.recordyourwork.calendar.service.CalendarService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class CalendarServiceTest {

    @Test
    void generates24HourlySlotsForAsiaKolkataAndHighlightsOnlyToday() {
        // 2026-12-31T10:30:00Z == 2026-12-31T16:00:00+05:30 (Asia/Kolkata)
        Instant fixedNow = Instant.parse("2026-12-31T10:30:00Z");
        CalendarService service = new CalendarService(Clock.fixed(fixedNow, ZoneId.of("UTC")));
        ZoneId kolkata = ZoneId.of("Asia/Kolkata");

        LocalDate today = service.todayInZone(kolkata);
        assertEquals(LocalDate.of(2026, 12, 31), today);

        List<HourlySlotDto> todaySlots = service.generateHourlySlots(today, kolkata);
        assertEquals(24, todaySlots.size());
        assertEquals(1440, service.totalElapsedMinutesInDay(today, kolkata));
        assertTrue(todaySlots.stream().filter(HourlySlotDto::currentHour).count() == 1);
        assertTrue(todaySlots.get(16).currentHour());

        List<HourlySlotDto> tomorrowSlots = service.generateHourlySlots(today.plusDays(1), kolkata);
        assertEquals(24, tomorrowSlots.size());
        assertFalse(tomorrowSlots.stream().anyMatch(HourlySlotDto::currentHour));
    }

    @Test
    void handlesDstSpringForwardAndFallBackTransitions() {
        Instant fixedNow = Instant.parse("2026-03-08T12:00:00Z");
        CalendarService service = new CalendarService(Clock.fixed(fixedNow, ZoneId.of("UTC")));
        ZoneId ny = ZoneId.of("America/New_York");

        // Spring forward in US Eastern: 23 real hours
        LocalDate springForward = LocalDate.of(2026, 3, 8);
        List<HourlySlotDto> springSlots = service.generateHourlySlots(springForward, ny);
        assertEquals(23, springSlots.size());
        assertEquals(1380, service.totalElapsedMinutesInDay(springForward, ny));

        // Fall back in US Eastern: 25 real hours
        LocalDate fallBack = LocalDate.of(2026, 11, 1);
        List<HourlySlotDto> fallSlots = service.generateHourlySlots(fallBack, ny);
        assertEquals(25, fallSlots.size());
        assertEquals(1500, service.totalElapsedMinutesInDay(fallBack, ny));
    }
}
