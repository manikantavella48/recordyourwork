package com.recordyourwork.notification.dto;

import java.time.Instant;

public record NotificationDto(
        Long notificationId,
        Long activityId,
        String notificationType,
        String title,
        String message,
        Integer scheduledHour,
        String deliveryStatus,
        String actionTaken,
        Instant scheduledAt,
        Instant deliveredAt,
        Instant openedAt,
        Instant createdAt
) {
}
