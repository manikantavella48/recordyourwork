package com.recordyourwork.app.network;

import com.recordyourwork.app.models.Phase4To10Dtos;
import java.util.List;
import java.util.Map;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface InsightsAndNotificationsApi {

    @GET("api/notifications")
    Call<Phase4To10Dtos.NotificationSummaryResponse> getNotifications(@Query("page") int page, @Query("size") int size);

    @POST("api/notifications/evaluate")
    Call<List<Phase4To10Dtos.NotificationDto>> evaluateHourly();

    @PATCH("api/notifications/{id}/delivered")
    Call<Phase4To10Dtos.NotificationDto> markDelivered(@Path("id") long id);

    @GET("api/reports/{period}")
    Call<Phase4To10Dtos.ProductivityReportResponse> getReport(@Path("period") String period, @Query("date") String date);

    @GET("api/goals")
    Call<List<Phase4To10Dtos.GoalResponse>> listGoals();

    @POST("api/goals")
    Call<Phase4To10Dtos.GoalResponse> createGoal(@Body Phase4To10Dtos.GoalRequest req);

    @GET("api/habits")
    Call<List<Phase4To10Dtos.HabitResponse>> listHabits();

    @POST("api/habits/{id}/logs")
    Call<Phase4To10Dtos.HabitResponse> logHabit(@Path("id") long habitId, @Body Map<String, String> body);
}
