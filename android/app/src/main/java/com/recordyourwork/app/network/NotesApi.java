package com.recordyourwork.app.network;

import com.recordyourwork.app.models.ActivityDtos;
import java.util.List;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

public interface NotesApi {
    @GET("api/activities/{id}/notes")
    Call<List<ActivityDtos.NoteResponse>> listNotes(@Path("id") long activityId);

    @POST("api/activities/{id}/notes")
    Call<ActivityDtos.NoteResponse> addNote(@Path("id") long activityId, @Body ActivityDtos.NoteRequest request);

    @PUT("api/notes/{id}")
    Call<ActivityDtos.NoteResponse> updateNote(@Path("id") long noteId, @Body ActivityDtos.NoteRequest request);

    @DELETE("api/notes/{id}")
    Call<Void> deleteNote(@Path("id") long noteId);
}
