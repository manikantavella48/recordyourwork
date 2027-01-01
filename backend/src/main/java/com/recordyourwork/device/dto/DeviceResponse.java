package com.recordyourwork.device.dto;

import java.time.Instant;

public record DeviceResponse(
        Long deviceId,
        String platform,
        String deviceIdentifier,
        boolean hasPushToken,
        Instant lastSeenAt,
        Instant createdAt
) {
}
