package com.recordyourwork.calendar.service;

import com.recordyourwork.calendar.dto.HourlySlotDto;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class CalendarService {

    private static final DateTimeFormatter HOUR_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private final Clock clock;

    public CalendarService() {
        this(Clock.systemUTC());
    }

    public CalendarService(Clock clock) {
        this.clock = clock;
    }

    public LocalDate todayInZone(ZoneId zoneId) {
        return Instant.now(clock).atZone(zoneId).toLocalDate();
    }

    public ZonedDateTime nowInZone(ZoneId zoneId) {
        return Instant.now(clock).atZone(zoneId);
    }

    public Instant toUtcInstant(LocalDate date, LocalTime time, ZoneId zoneId) {
        return ZonedDateTime.of(date, time, zoneId).toInstant();
    }

    /**
     * Dynamically generates hourly timetable intervals for a local date in the given IANA timezone.
     * Handles DST transitions where a local calendar day has 23 or 25 real elapsed hours without storing empty DB rows.
     */
    public List<HourlySlotDto> generateHourlySlots(LocalDate date, ZoneId zoneId) {
        Instant now = Instant.now(clock);
        LocalDate userToday = now.atZone(zoneId).toLocalDate();
        boolean isToday = userToday.equals(date);

        ZonedDateTime dayStart = date.atStartOfDay(zoneId);
        ZonedDateTime nextDayStart = date.plusDays(1).atStartOfDay(zoneId);
        Instant dayStartInstant = dayStart.toInstant();
        Instant dayEndInstant = nextDayStart.toInstant();

        List<HourlySlotDto> slots = new ArrayList<>(25);
        Instant cursor = dayStartInstant;
        int index = 0;

        while (cursor.isBefore(dayEndInstant)) {
            Instant next = cursor.plus(Duration.ofHours(1));
            if (next.isAfter(dayEndInstant)) {
                next = dayEndInstant;
            }

            ZonedDateTime localStart = cursor.atZone(zoneId);
            ZonedDateTime localEnd = next.atZone(zoneId);
            int durationMinutes = (int) Duration.between(cursor, next).toMinutes();
            boolean isCurrent = isToday && !now.isBefore(cursor) && now.isBefore(next);

            String startLabel = localStart.toLocalTime().format(HOUR_FORMAT);
            String endLabel = next.equals(dayEndInstant) ? "24:00" : localEnd.toLocalTime().format(HOUR_FORMAT);

            slots.add(new HourlySlotDto(
                    index,
                    localStart.getHour(),
                    startLabel + " - " + endLabel,
                    localStart.toLocalTime(),
                    next.equals(dayEndInstant) ? LocalTime.of(23, 59, 59) : localEnd.toLocalTime(),
                    cursor,
                    next,
                    durationMinutes,
                    isCurrent
            ));

            cursor = next;
            index++;
        }

        return slots;
    }

    public int totalElapsedMinutesInDay(LocalDate date, ZoneId zoneId) {
        Instant start = date.atStartOfDay(zoneId).toInstant();
        Instant end = date.plusDays(1).atStartOfDay(zoneId).toInstant();
        return (int) Duration.between(start, end).toMinutes();
    }
}
