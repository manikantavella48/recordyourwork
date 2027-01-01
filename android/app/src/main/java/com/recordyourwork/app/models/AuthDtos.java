package com.recordyourwork.app.models;

public final class AuthDtos {

    private AuthDtos() {
    }

    public static class RegisterRequest {
        public String fullName;
        public String email;
        public String password;
        public String confirmPassword;
        public Boolean acceptTerms = true;

        public RegisterRequest(String fullName, String email, String password, String confirmPassword) {
            this.fullName = fullName;
            this.email = email;
            this.password = password;
            this.confirmPassword = confirmPassword;
        }
    }

    public static class LoginRequest {
        public String email;
        public String password;
        public Boolean rememberMe = true;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class RefreshRequest {
        public String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class UserProfileResponse {
        public Long userId;
        public String fullName;
        public String email;
        public String role;
        public String status;
        public boolean emailVerified;
        public String timezone;
        public boolean notificationEnabled;
        public String workingStart;
        public String workingEnd;
        public String theme;
        public String language;
    }

    public static class UpdateProfileRequest {
        public String fullName;
        public String timezone;
        public Boolean notificationEnabled;
        public String theme;
        public String language;
    }

    public static class AuthResponse {
        public String tokenType;
        public String accessToken;
        public long expiresInSeconds;
        public String refreshToken;
        public UserProfileResponse user;
        public String message;
    }
}
