package com.recordyourwork.notification.dto;

import com.recordyourwork.common.PagedResponse;
import java.util.List;

public record NotificationSummaryResponse(
        boolean notificationEnabled,
        String timezone,
        long unreadCount,
        List<NotificationDto> pendingDelivery,
        PagedResponse<NotificationDto> history
) {
}
