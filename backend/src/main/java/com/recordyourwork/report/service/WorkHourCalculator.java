package com.recordyourwork.report.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Computes planned and non-overlapping actual work hours from recorded activity intervals.
 */
@Component
public class WorkHourCalculator {

    public record WorkHourMetrics(
            int totalActivities,
            int completedCount,
            int partiallyCompletedCount,
            int pendingCount,
            int skippedCount,
            double totalPlannedHours,
            double totalActualHours,
            double completedHours,
            double partiallyCompletedHours,
            double pendingHours,
            double skippedHours,
            double averageCompletionPercentage
    ) {
    }

    private record TimeSpan(long startMs, long endMs) {
    }

    public Long resolveEffectiveDepartmentId(
            Activity activity,
            Map<Long, List<FacultyDepartmentHistory>> historyByUser,
            Map<Long, Long> currentDeptByUser
    ) {
        if (activity.getDepartmentId() != null) {
            return activity.getDepartmentId();
        }
        List<FacultyDepartmentHistory> history = historyByUser != null
                ? historyByUser.get(activity.getUserId())
                : null;
        Instant point = activity.getStartDatetime() != null ? activity.getStartDatetime() : activity.getCreatedAt();
        if (history != null && point != null) {
            for (FacultyDepartmentHistory h : history) {
                boolean afterStart = !point.isBefore(h.getAssignedFrom());
                boolean beforeEnd = h.getAssignedTo() == null || !point.isAfter(h.getAssignedTo());
                if (afterStart && beforeEnd) {
                    return h.getDepartmentId();
                }
            }
        }
        return currentDeptByUser != null ? currentDeptByUser.get(activity.getUserId()) : null;
    }

    public WorkHourMetrics calculate(List<Activity> activities) {
        if (activities == null || activities.isEmpty()) {
            return new WorkHourMetrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        int total = 0;
        int completedCount = 0;
        int partialCount = 0;
        int pendingCount = 0;
        int skippedCount = 0;

        double plannedMinutes = 0;
        double completedMinutes = 0;
        double partialMinutes = 0;
        double pendingMinutes = 0;
        double skippedMinutes = 0;
        double sumPct = 0;

        Map<Long, List<TimeSpan>> actualSpansByUser = new HashMap<>();

        for (Activity a : activities) {
            if (a.getDeletedAt() != null) {
                continue;
            }
            total++;
            double planned = Math.max(0, Duration.between(a.getStartTime(), a.getEndTime()).toMinutes());
            double pct = a.getCompletionPercentage() != null ? a.getCompletionPercentage().doubleValue() : 0.0;
            sumPct += pct;
            plannedMinutes += planned;

            switch (a.getStatus()) {
                case COMPLETED -> {
                    completedCount++;
                    completedMinutes += planned;
                }
                case PARTIALLY_COMPLETED -> {
                    partialCount++;
                    partialMinutes += planned * (pct / 100.0);
                }
                case NOT_STARTED, IN_PROGRESS -> {
                    pendingCount++;
                    pendingMinutes += planned;
                }
                case SKIPPED -> {
                    skippedCount++;
                    skippedMinutes += planned;
                }
            }

            TimeSpan validActualSpan = resolveValidActualSpan(a, planned, pct);
            if (validActualSpan != null) {
                actualSpansByUser.computeIfAbsent(a.getUserId(), k -> new ArrayList<>()).add(validActualSpan);
            }
        }

        double nonOverlappingActualMinutes = 0;
        for (List<TimeSpan> spans : actualSpansByUser.values()) {
            nonOverlappingActualMinutes += sumMergedMinutes(spans);
        }

        double avgPct = total == 0 ? 0.0 : round2(sumPct / total);
        return new WorkHourMetrics(
                total,
                completedCount,
                partialCount,
                pendingCount,
                skippedCount,
                round2(plannedMinutes / 60.0),
                round2(nonOverlappingActualMinutes / 60.0),
                round2(completedMinutes / 60.0),
                round2(partialMinutes / 60.0),
                round2(pendingMinutes / 60.0),
                round2(skippedMinutes / 60.0),
                avgPct
        );
    }

    private TimeSpan resolveValidActualSpan(Activity a, double plannedMinutes, double pct) {
        if (a.getStatus() == ActivityStatus.SKIPPED || a.getStatus() == ActivityStatus.NOT_STARTED) {
            if (a.getActualDurationMinutes() <= 0
                    && (a.getActualStart() == null || a.getActualEnd() == null)) {
                return null;
            }
        }

        if (a.getActualStart() != null && a.getActualEnd() != null
                && a.getActualEnd().isAfter(a.getActualStart())) {
            return new TimeSpan(a.getActualStart().toEpochMilli(), a.getActualEnd().toEpochMilli());
        }

        long baseStartMs = a.getStartDatetime() != null ? a.getStartDatetime().toEpochMilli() : 0L;
        if (baseStartMs == 0L) {
            return null;
        }

        long validMinutes = 0L;
        if (a.getActualDurationMinutes() > 0) {
            validMinutes = a.getActualDurationMinutes();
        } else if (a.getStatus() == ActivityStatus.COMPLETED) {
            validMinutes = Math.round(plannedMinutes);
        } else if (a.getStatus() == ActivityStatus.PARTIALLY_COMPLETED || a.getStatus() == ActivityStatus.IN_PROGRESS) {
            validMinutes = Math.round(plannedMinutes * (pct / 100.0));
        }

        if (validMinutes <= 0L) {
            return null;
        }
        return new TimeSpan(baseStartMs, baseStartMs + validMinutes * 60_000L);
    }

    private double sumMergedMinutes(List<TimeSpan> spans) {
        if (spans.isEmpty()) {
            return 0.0;
        }
        spans.sort(Comparator.comparingLong(TimeSpan::startMs).thenComparingLong(TimeSpan::endMs));
        long totalMs = 0L;
        long curStart = spans.get(0).startMs();
        long curEnd = spans.get(0).endMs();

        for (int i = 1; i < spans.size(); i++) {
            TimeSpan next = spans.get(i);
            if (next.startMs() <= curEnd) {
                curEnd = Math.max(curEnd, next.endMs());
            } else {
                totalMs += Math.max(0L, curEnd - curStart);
                curStart = next.startMs();
                curEnd = next.endMs();
            }
        }
        totalMs += Math.max(0L, curEnd - curStart);
        return totalMs / 60_000.0;
    }

    public double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
