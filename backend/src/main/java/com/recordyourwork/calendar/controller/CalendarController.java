package com.recordyourwork.calendar.controller;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.calendar.dto.CalendarDaySummaryDto;
import com.recordyourwork.calendar.dto.CalendarRangeResponse;
import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.security.SecurityUtils;
import com.recordyourwork.user.service.UserService;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/calendar")
public class CalendarController {

    private final ActivityRepository activityRepository;
    private final CalendarService calendarService;
    private final UserService userService;

    public CalendarController(
            ActivityRepository activityRepository,
            CalendarService calendarService,
            UserService userService
    ) {
        this.activityRepository = activityRepository;
        this.calendarService = calendarService;
        this.userService = userService;
    }

    @GetMapping("/week")
    public ResponseEntity<CalendarRangeResponse> getWeek(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        Long userId = SecurityUtils.getCurrentUserId();
        ZoneId zone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(zone);
        LocalDate anchor = date != null ? date : today;
        LocalDate start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(6);

        return ResponseEntity.ok(buildRange("WEEK", zone, today, start, end, anchor.getMonthValue()));
    }

    @GetMapping("/month")
    public ResponseEntity<CalendarRangeResponse> getMonth(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month
    ) {
        Long userId = SecurityUtils.getCurrentUserId();
        ZoneId zone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(zone);
        YearMonth ym = YearMonth.of(year != null ? year : today.getYear(), month != null ? month : today.getMonthValue());
        LocalDate first = ym.atDay(1);
        LocalDate last = ym.atEndOfMonth();
        LocalDate gridStart = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate gridEnd = last.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));

        return ResponseEntity.ok(buildRange("MONTH", zone, today, gridStart, gridEnd, ym.getMonthValue()));
    }

    private CalendarRangeResponse buildRange(
            String viewType,
            ZoneId zone,
            LocalDate today,
            LocalDate start,
            LocalDate end,
            int targetMonth
    ) {
        Long userId = SecurityUtils.getCurrentUserId();
        Map<LocalDate, List<Activity>> byDate = activityRepository
                .findActiveByUserAndDateBetween(userId, start, end)
                .stream()
                .collect(Collectors.groupingBy(Activity::getActivityDate));

        List<CalendarDaySummaryDto> days = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            List<Activity> list = byDate.getOrDefault(d, List.of());
            int completed = 0;
            int inProg = 0;
            int partial = 0;
            int notStarted = 0;
            int skipped = 0;
            int plannedMin = 0;
            int actualMin = 0;
            double sumPct = 0.0;

            for (Activity a : list) {
                plannedMin += (int) Math.max(0, Duration.between(a.getStartTime(), a.getEndTime()).toMinutes());
                actualMin += a.getActualDurationMinutes();
                sumPct += a.getCompletionPercentage() != null ? a.getCompletionPercentage().doubleValue() : 0.0;
                switch (a.getStatus()) {
                    case COMPLETED -> completed++;
                    case IN_PROGRESS -> inProg++;
                    case PARTIALLY_COMPLETED -> partial++;
                    case NOT_STARTED -> notStarted++;
                    case SKIPPED -> skipped++;
                }
            }

            double avgPct = list.isEmpty() ? 0.0 : Math.round((sumPct / list.size()) * 100.0) / 100.0;
            days.add(new CalendarDaySummaryDto(
                    d,
                    d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    list.size(),
                    completed,
                    inProg,
                    partial,
                    notStarted,
                    skipped,
                    plannedMin,
                    actualMin,
                    avgPct,
                    d.equals(today),
                    d.getMonthValue() == targetMonth
            ));
        }

        return new CalendarRangeResponse(viewType, zone.getId(), start, end, today, days);
    }
}
