package com.recordyourwork.report.dto;

import com.recordyourwork.common.BadRequestException;
import java.util.Locale;

public enum ReportPeriod {
    DAILY,
    WEEKLY,
    MONTHLY,
    QUARTERLY,
    HALF_YEARLY,
    YEARLY;

    public static ReportPeriod parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("Report period is required");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (normalized) {
            case "DAILY", "DAY" -> DAILY;
            case "WEEKLY", "WEEK" -> WEEKLY;
            case "MONTHLY", "MONTH" -> MONTHLY;
            case "QUARTERLY", "QUARTER" -> QUARTERLY;
            case "HALF_YEARLY", "HALFYEARLY", "HALF_YEAR" -> HALF_YEARLY;
            case "YEARLY", "YEAR", "ANNUAL" -> YEARLY;
            default -> throw new BadRequestException("Unsupported report period: " + raw);
        };
    }
}
