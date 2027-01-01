package com.recordyourwork.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.recordyourwork.user.dto.UserProfileResponse;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthResponse(
        String tokenType,
        String accessToken,
        long expiresInSeconds,
        String refreshToken,
        UserProfileResponse user,
        String message,
        String devToken
) {
}
