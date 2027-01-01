package com.recordyourwork.app.network;

import com.recordyourwork.app.models.AuthDtos;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;

public interface AuthApi {
    @POST("api/auth/register")
    Call<AuthDtos.AuthResponse> register(@Body AuthDtos.RegisterRequest request);

    @POST("api/auth/login")
    Call<AuthDtos.AuthResponse> login(@Body AuthDtos.LoginRequest request);

    @POST("api/auth/refresh")
    Call<AuthDtos.AuthResponse> refresh(@Body AuthDtos.RefreshRequest request);

    @POST("api/auth/logout")
    Call<AuthDtos.AuthResponse> logout(@Body AuthDtos.RefreshRequest request);

    @GET("api/users/me")
    Call<AuthDtos.UserProfileResponse> getMe();

    @PUT("api/users/me")
    Call<AuthDtos.UserProfileResponse> updateMe(@Body AuthDtos.UpdateProfileRequest request);
}
