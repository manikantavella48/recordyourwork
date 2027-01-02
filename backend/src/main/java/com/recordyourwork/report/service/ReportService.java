package com.recordyourwork.report.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.category.repository.CategoryRepository;
import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse.CategoryAllocationDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.PeriodComparisonDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.TrendPointDto;
import com.recordyourwork.report.dto.ReportPeriod;
import com.recordyourwork.user.service.UserService;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    private final ActivityRepository activityRepository;
    private final CategoryRepository categoryRepository;
    private final CalendarService calendarService;
    private final UserService userService;
    private final WorkHourCalculator workHourCalculator;

    public ReportService(
            ActivityRepository activityRepository,
            CategoryRepository categoryRepository,
            CalendarService calendarService,
            UserService userService,
            WorkHourCalculator workHourCalculator
    ) {
        this.activityRepository = activityRepository;
        this.categoryRepository = categoryRepository;
        this.calendarService = calendarService;
        this.userService = userService;
        this.workHourCalculator = workHourCalculator;
    }

    @Transactional(readOnly = true)
    public ProductivityReportResponse generateReport(Long userId, ReportPeriod period, LocalDate anchorDate) {
        ZoneId zone = userService.getUserZoneId(userId);
        LocalDate effectiveAnchor = anchorDate != null ? anchorDate : calendarService.todayInZone(zone);

        DateRange current = resolveRange(period, effectiveAnchor);
        DateRange previous = resolvePreviousRange(period, current.start());

        List<Activity> currentActivities = activityRepository.findActiveByUserAndDateBetween(
                userId, current.start(), current.end());
        List<Activity> prevActivities = activityRepository.findActiveByUserAndDateBetween(
                userId, previous.start(), previous.end());

        Map<Long, Category> categories = categoryRepository.findActiveForUser(userId).stream()
                .collect(Collectors.toMap(Category::getCategoryId, c -> c, (a, b) -> a));

        AggregateMetrics currMetrics = aggregate(currentActivities);
        AggregateMetrics prevMetrics = aggregate(prevActivities);

        List<CategoryAllocationDto> categoryBreakdown = buildCategoryBreakdown(currentActivities, categories);
        List<TrendPointDto> trendPoints = buildTrends(period, current, currentActivities);

        PeriodComparisonDto comparison = new PeriodComparisonDto(
                previous.label(),
                previous.start(),
                previous.end(),
                prevMetrics.completionPercentage,
                round2(currMetrics.completionPercentage - prevMetrics.completionPercentage),
                prevMetrics.plannedHours,
                prevMetrics.completedHours,
                round2(currMetrics.completedHours - prevMetrics.completedHours)
        );

        return new ProductivityReportResponse(
                period,
                current.label(),
                zone.getId(),
                current.start(),
                current.end(),
                currMetrics.totalCount,
                currMetrics.completedCount,
                currMetrics.partialCount,
                currMetrics.pendingCount,
                currMetrics.skippedCount,
                currMetrics.plannedHours,
                currMetrics.completedHours,
                currMetrics.partialHours,
                currMetrics.pendingHours,
                currMetrics.skippedHours,
                currMetrics.actualProductiveHours,
                currMetrics.completionPercentage,
                categoryBreakdown,
                trendPoints,
                comparison
        );
    }

    private DateRange resolveRange(ReportPeriod period, LocalDate anchor) {
        return switch (period) {
            case DAILY -> new DateRange(anchor, anchor, anchor.toString());
            case WEEKLY -> {
                LocalDate start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate end = start.plusDays(6);
                yield new DateRange(start, end, "Week of " + start);
            }
            case MONTHLY -> {
                YearMonth ym = YearMonth.from(anchor);
                yield new DateRange(
                        ym.atDay(1),
                        ym.atEndOfMonth(),
                        ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear()
                );
            }
            case QUARTERLY -> {
                int q = (anchor.getMonthValue() - 1) / 3 + 1;
                int startMonth = (q - 1) * 3 + 1;
                LocalDate start = LocalDate.of(anchor.getYear(), startMonth, 1);
                LocalDate end = start.plusMonths(2).with(TemporalAdjusters.lastDayOfMonth());
                yield new DateRange(start, end, "Q" + q + " " + anchor.getYear());
            }
            case HALF_YEARLY -> {
                int h = anchor.getMonthValue() <= 6 ? 1 : 2;
                int startMonth = h == 1 ? 1 : 7;
                LocalDate start = LocalDate.of(anchor.getYear(), startMonth, 1);
                LocalDate end = start.plusMonths(5).with(TemporalAdjusters.lastDayOfMonth());
                yield new DateRange(start, end, "H" + h + " " + anchor.getYear());
            }
            case YEARLY -> {
                LocalDate start = LocalDate.of(anchor.getYear(), Month.JANUARY, 1);
                LocalDate end = LocalDate.of(anchor.getYear(), Month.DECEMBER, 31);
                yield new DateRange(start, end, String.valueOf(anchor.getYear()));
            }
        };
    }

    private DateRange resolvePreviousRange(ReportPeriod period, LocalDate currentStart) {
        return switch (period) {
            case DAILY -> resolveRange(ReportPeriod.DAILY, currentStart.minusDays(1));
            case WEEKLY -> resolveRange(ReportPeriod.WEEKLY, currentStart.minusWeeks(1));
            case MONTHLY -> resolveRange(ReportPeriod.MONTHLY, currentStart.minusMonths(1));
            case QUARTERLY -> resolveRange(ReportPeriod.QUARTERLY, currentStart.minusMonths(3));
            case HALF_YEARLY -> resolveRange(ReportPeriod.HALF_YEARLY, currentStart.minusMonths(6));
            case YEARLY -> resolveRange(ReportPeriod.YEARLY, currentStart.minusYears(1));
        };
    }

    private List<CategoryAllocationDto> buildCategoryBreakdown(
            List<Activity> activities, Map<Long, Category> categories) {
        Map<String, List<Activity>> grouped = new LinkedHashMap<>();
        Map<String, String> colors = new LinkedHashMap<>();

        for (Activity a : activities) {
            Category cat = a.getCategoryId() != null ? categories.get(a.getCategoryId()) : null;
            String name = cat != null ? cat.getCategoryName() : "Uncategorized";
            String color = cat != null ? cat.getColorCode() : "#64748B";
            grouped.computeIfAbsent(name, k -> new ArrayList<>()).add(a);
            colors.putIfAbsent(name, color);
        }

        return grouped.entrySet().stream()
                .map(entry -> {
                    AggregateMetrics m = aggregate(entry.getValue());
                    return new CategoryAllocationDto(
                            entry.getKey(),
                            colors.get(entry.getKey()),
                            m.totalCount,
                            m.plannedHours,
                            m.completedHours,
                            m.actualProductiveHours,
                            m.completionPercentage
                    );
                })
                .sorted(Comparator.comparingDouble(CategoryAllocationDto::plannedHours).reversed())
                .toList();
    }

    private List<TrendPointDto> buildTrends(
            ReportPeriod period, DateRange range, List<Activity> activities) {
        List<TrendPointDto> points = new ArrayList<>();
        if (period == ReportPeriod.DAILY || period == ReportPeriod.WEEKLY || period == ReportPeriod.MONTHLY) {
            Map<LocalDate, List<Activity>> byDate = activities.stream()
                    .collect(Collectors.groupingBy(Activity::getActivityDate));
            for (LocalDate d = range.start(); !d.isAfter(range.end()); d = d.plusDays(1)) {
                AggregateMetrics m = aggregate(byDate.getOrDefault(d, List.of()));
                String label = period == ReportPeriod.WEEKLY
                        ? d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth()
                        : d.toString();
                points.add(new TrendPointDto(
                        label, d, d, m.plannedHours, m.completedHours, m.actualProductiveHours, m.completionPercentage));
            }
        } else {
            YearMonth startYm = YearMonth.from(range.start());
            YearMonth endYm = YearMonth.from(range.end());
            Map<YearMonth, List<Activity>> byYm = activities.stream()
                    .collect(Collectors.groupingBy(a -> YearMonth.from(a.getActivityDate())));
            for (YearMonth ym = startYm; !ym.isAfter(endYm); ym = ym.plusMonths(1)) {
                AggregateMetrics m = aggregate(byYm.getOrDefault(ym, List.of()));
                points.add(new TrendPointDto(
                        ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear(),
                        ym.atDay(1),
                        ym.atEndOfMonth(),
                        m.plannedHours,
                        m.completedHours,
                        m.actualProductiveHours,
                        m.completionPercentage
                ));
            }
        }
        return points;
    }

    private AggregateMetrics aggregate(List<Activity> activities) {
        var m = workHourCalculator.calculate(activities);
        return new AggregateMetrics(
                m.totalActivities(),
                m.completedCount(),
                m.partiallyCompletedCount(),
                m.pendingCount(),
                m.skippedCount(),
                m.totalPlannedHours(),
                m.completedHours(),
                m.partiallyCompletedHours(),
                m.pendingHours(),
                m.skippedHours(),
                m.totalActualHours(),
                m.averageCompletionPercentage()
        );
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record DateRange(LocalDate start, LocalDate end, String label) {
    }

    private record AggregateMetrics(
            int totalCount,
            int completedCount,
            int partialCount,
            int pendingCount,
            int skippedCount,
            double plannedHours,
            double completedHours,
            double partialHours,
            double pendingHours,
            double skippedHours,
            double actualProductiveHours,
            double completionPercentage
    ) {
    }
}
