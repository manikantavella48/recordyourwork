package com.recordyourwork.device.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterDeviceRequest(
        @NotBlank(message = "Platform is required")
        @Size(max = 30)
        String platform,

        @NotBlank(message = "Device identifier is required")
        @Size(max = 180)
        String deviceIdentifier,

        @Size(max = 512)
        String pushToken
) {
}
