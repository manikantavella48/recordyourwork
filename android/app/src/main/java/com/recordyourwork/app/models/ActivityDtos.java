package com.recordyourwork.app.models;

import java.util.List;

public final class ActivityDtos {

    private ActivityDtos() {
    }

    public static class ActivityRequest {
        public String activityUuid;
        public String title;
        public String description;
        public String activityDate;
        public String startTime;
        public String endTime;
        public Long categoryId;
        public String priority;
        public String status;
        public Double completionPercentage;
        public String remarks;
        public Long version;
        public String clientOperationId;
    }

    public static class ActivityStatusUpdateRequest {
        public String status;
        public Double completionPercentage;
        public String remarks;
        public Long version;
    }

    public static class ActivityResponse {
        public Long activityId;
        public String activityUuid;
        public Long userId;
        public Long categoryId;
        public String categoryName;
        public String categoryColor;
        public String title;
        public String description;
        public String activityDate;
        public String startTime;
        public String endTime;
        public int plannedDurationMinutes;
        public int actualDurationMinutes;
        public String priority;
        public String status;
        public Double completionPercentage;
        public String remarks;
        public Long version;
        public String updatedAt;
        public String deletedAt;
    }

    public static class HourlySlotDto {
        public int slotIndex;
        public int hourOfDay;
        public String label;
        public String startTime;
        public String endTime;
        public int durationMinutes;
        public boolean currentHour;
    }

    public static class DailyPlanSummaryDto {
        public int totalActivities;
        public int completedCount;
        public int inProgressCount;
        public int partiallyCompletedCount;
        public int notStartedCount;
        public int skippedCount;
        public int totalPlannedMinutes;
        public int totalActualMinutes;
    }

    public static class DailyPlanResponse {
        public String date;
        public String dayOfWeek;
        public String timezone;
        public boolean today;
        public DailyPlanSummaryDto summary;
        public List<HourlySlotDto> hourlySlots;
        public List<ActivityResponse> activities;
    }

    public static class NoteRequest {
        public String noteUuid;
        public String noteTitle;
        public String noteContent;
        public Long version;
    }

    public static class NoteResponse {
        public Long noteId;
        public String noteUuid;
        public Long activityId;
        public Long userId;
        public String noteTitle;
        public String noteContent;
        public Long version;
        public String createdAt;
        public String updatedAt;
        public String deletedAt;
    }
}
