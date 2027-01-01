package com.recordyourwork.planner.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CopyPlanRequest(
        @NotNull(message = "Target date is required")
        LocalDate targetDate
) {
}
