package com.recordyourwork.planner.dto;

import com.recordyourwork.activity.dto.ActivityResponse;
import java.time.LocalDate;
import java.util.List;

public record CopyPlanResponse(
        LocalDate sourceDate,
        LocalDate targetDate,
        int copiedCount,
        List<ActivityResponse> copiedActivities
) {
}
