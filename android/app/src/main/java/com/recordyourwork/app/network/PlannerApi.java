package com.recordyourwork.app.network;

import com.recordyourwork.app.models.ActivityDtos;
import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;

public interface PlannerApi {
    @GET("api/plans/today")
    Call<ActivityDtos.DailyPlanResponse> getTodayPlan();

    @GET("api/plans/{date}")
    Call<ActivityDtos.DailyPlanResponse> getPlanForDate(@Path("date") String isoDate);
}
