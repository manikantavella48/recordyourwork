package com.recordyourwork.app.network;

import com.recordyourwork.app.models.SyncDtos;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface SyncApi {
    @POST("api/sync/push")
    Call<SyncDtos.SyncPushResponse> push(@Body SyncDtos.SyncPushRequest request);

    @GET("api/sync/pull")
    Call<SyncDtos.SyncPullResponse> pull(@Query("since") String sinceIso);
}
