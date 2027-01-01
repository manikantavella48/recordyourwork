package com.recordyourwork.app.models;

import java.util.List;

public final class Phase4To10Dtos {

    private Phase4To10Dtos() {
    }

    public static class NotificationDto {
        public Long notificationId;
        public Long activityId;
        public String notificationType;
        public String title;
        public String message;
        public Integer scheduledHour;
        public String deliveryStatus;
        public String scheduledAt;
    }

    public static class NotificationSummaryResponse {
        public boolean notificationEnabled;
        public String timezone;
        public long unreadCount;
        public List<NotificationDto> pendingDelivery;
    }

    public static class ProductivityReportResponse {
        public String period;
        public String periodLabel;
        public int totalActivities;
        public int completedCount;
        public double plannedHours;
        public double completedHours;
        public double actualProductiveHours;
        public double overallCompletionPercentage;
    }

    public static class GoalRequest {
        public String title;
        public double targetValue;
        public double currentValue;
        public String unit;
        public String period;
        public String startDate;
        public String endDate;
    }

    public static class GoalResponse {
        public Long goalId;
        public String title;
        public double targetValue;
        public double currentValue;
        public double progressPercentage;
        public String unit;
        public String status;
    }

    public static class HabitResponse {
        public Long habitId;
        public String title;
        public String recurrenceRule;
        public int currentStreakDays;
        public boolean doneToday;
    }
}
