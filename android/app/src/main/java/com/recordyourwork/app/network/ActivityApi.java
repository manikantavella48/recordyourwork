package com.recordyourwork.app.network;

import com.recordyourwork.app.models.ActivityDtos;
import java.util.List;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

public interface ActivityApi {
    @POST("api/activities")
    Call<ActivityDtos.ActivityResponse> createActivity(@Body ActivityDtos.ActivityRequest request);

    @GET("api/activities/date/{date}")
    Call<List<ActivityDtos.ActivityResponse>> listByDate(@Path("date") String isoDate);

    @GET("api/activities/{id}")
    Call<ActivityDtos.ActivityResponse> getActivity(@Path("id") long id);

    @PUT("api/activities/{id}")
    Call<ActivityDtos.ActivityResponse> updateActivity(@Path("id") long id, @Body ActivityDtos.ActivityRequest request);

    @PATCH("api/activities/{id}/status")
    Call<ActivityDtos.ActivityResponse> updateStatus(@Path("id") long id, @Body ActivityDtos.ActivityStatusUpdateRequest request);

    @DELETE("api/activities/{id}")
    Call<Void> deleteActivity(@Path("id") long id);
}
