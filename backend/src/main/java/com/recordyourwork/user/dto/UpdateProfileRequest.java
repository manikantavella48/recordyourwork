package com.recordyourwork.user.dto;

import jakarta.validation.constraints.Size;
import java.time.LocalTime;

public record UpdateProfileRequest(
        @Size(min = 1, max = 120, message = "Full name must be between 1 and 120 characters")
        String fullName,
        @Size(max = 30, message = "Mobile number must be at most 30 characters")
        String mobileNumber,
        @Size(max = 64, message = "Timezone must be a valid IANA identifier")
        String timezone,
        Boolean notificationEnabled,
        LocalTime workingStart,
        LocalTime workingEnd,
        @Size(max = 20)
        String theme,
        @Size(max = 16)
        String language
) {
}
