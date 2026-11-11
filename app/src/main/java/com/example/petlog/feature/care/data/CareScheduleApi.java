package com.example.petlog.feature.care.data;

import com.google.gson.JsonObject;
import java.util.List;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Query;

/** 기존 pets, care_schedules에 연결하는 케어 전용 API입니다. */
public interface CareScheduleApi {
    @GET("auth/v1/user")
    Call<JsonObject> user();

    @GET("rest/v1/pets?select=id,name,owner_id,species&order=created_at.asc")
    Call<List<CareScheduleRepository.PetRow>> pets(@Query("owner_id") String owner);

    @Headers("Prefer: return=representation")
    @POST("rest/v1/pets")
    Call<List<CareScheduleRepository.PetRow>> createPet(@Body JsonObject body);

    @GET("rest/v1/care_schedules?select=id,pet_id,category,title,notes,scheduled_at,completed_at&order=scheduled_at.asc")
    Call<List<CareScheduleRepository.ScheduleRow>> schedules(@Query("pet_id") String pet,
                                                            @Query("id") String id);

    @Headers("Prefer: return=representation")
    @POST("rest/v1/care_schedules")
    Call<List<CareScheduleRepository.ScheduleRow>> createSchedule(@Body JsonObject body);

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/care_schedules")
    Call<List<CareScheduleRepository.ScheduleRow>> updateSchedule(
            @Query("id") String id, @Query("pet_id") String pet, @Body JsonObject body);

    @DELETE("rest/v1/care_schedules")
    Call<ResponseBody> deleteSchedule(@Query("id") String id, @Query("pet_id") String pet);
}
