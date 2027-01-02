package com.recordyourwork.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserAccountActionRequests() {
    public record StatusRequest(@NotBlank(message = "Status is required") String status) {}
    public record ResetPasswordRequest(
            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
            String newPassword
    ) {}
}
