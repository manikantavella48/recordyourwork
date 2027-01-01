package com.recordyourwork.activity.validation;

import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.common.BadRequestException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import org.springframework.stereotype.Component;

@Component
public class ActivityValidator {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    public void validateTimeRange(LocalTime startTime, LocalTime endTime) {
        if (startTime == null || endTime == null) {
            throw new BadRequestException("Start time and end time are required");
        }
        if (!endTime.isAfter(startTime)) {
            throw new BadRequestException(
                    "End time must be strictly after start time for same-day activities. Split overnight activities at midnight."
            );
        }
    }

    public BigDecimal resolveAndValidateCompletion(ActivityStatus status, BigDecimal requestedPercentage) {
        BigDecimal pct = requestedPercentage != null ? requestedPercentage : defaultForStatus(status);
        if (pct.compareTo(BigDecimal.ZERO) < 0 || pct.compareTo(HUNDRED) > 0) {
            throw new BadRequestException("Completion percentage must be between 0 and 100");
        }

        return switch (status) {
            case NOT_STARTED -> {
                if (requestedPercentage != null && requestedPercentage.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BadRequestException("NOT_STARTED activity must have 0% completion");
                }
                yield BigDecimal.ZERO;
            }
            case IN_PROGRESS -> {
                if (pct.compareTo(HUNDRED) == 0) {
                    throw new BadRequestException("Use COMPLETED status when completion percentage is 100");
                }
                yield pct;
            }
            case COMPLETED -> HUNDRED;
            case PARTIALLY_COMPLETED -> {
                if (pct.compareTo(BigDecimal.ZERO) <= 0 || pct.compareTo(HUNDRED) >= 0) {
                    throw new BadRequestException(
                            "PARTIALLY_COMPLETED status requires completion percentage strictly between 1 and 99"
                    );
                }
                yield pct;
            }
            case SKIPPED -> pct;
        };
    }

    public int validateAndComputeActualMinutes(Instant actualStart, Instant actualEnd) {
        if (actualStart != null && actualEnd != null) {
            if (!actualEnd.isAfter(actualStart)) {
                throw new BadRequestException("Actual end timestamp must be after actual start timestamp");
            }
            return (int) Duration.between(actualStart, actualEnd).toMinutes();
        }
        return 0;
    }

    private BigDecimal defaultForStatus(ActivityStatus status) {
        return switch (status) {
            case COMPLETED -> HUNDRED;
            case PARTIALLY_COMPLETED -> new BigDecimal("50");
            default -> BigDecimal.ZERO;
        };
    }
}
