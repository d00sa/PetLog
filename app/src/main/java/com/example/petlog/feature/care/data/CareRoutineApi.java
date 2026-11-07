package com.example.petlog.feature.care.data;

import com.google.gson.JsonObject;
import java.util.List;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface CareRoutineApi {
    @GET("rest/v1/care_routines?select=id,pet_id,category,title,notes,period,target_count&order=created_at.asc,id.asc")
    Call<List<CareRoutineRepository.RoutineRow>> routines(@Query("pet_id") String pet,
            @Query("id") String id, @Query("limit") int limit, @Query("offset") int offset);

    @Headers("Prefer: return=representation")
    @POST("rest/v1/care_routines")
    Call<List<CareRoutineRepository.RoutineRow>> addRoutine(@Body JsonObject body);

    @GET("rest/v1/care_records?select=id,routine_id,performed_on,performed_at,care_routines!inner(pet_id)&order=performed_at.desc,id.desc")
    Call<List<CareRoutineRepository.RecordRow>> records(@Query("care_routines.pet_id") String pet,
            @Query("performed_on") List<String> dates, @Query("limit") int limit, @Query("offset") int offset);

    @GET("rest/v1/care_records?select=id,routine_id,performed_on,performed_at")
    Call<List<CareRoutineRepository.RecordRow>> record(@Query("id") String id,
            @Query("routine_id") String routine);

    @Headers("Prefer: return=representation")
    @POST("rest/v1/care_records")
    Call<List<CareRoutineRepository.RecordRow>> addRecord(@Body JsonObject body);

    @DELETE("rest/v1/care_records")
    Call<ResponseBody> deleteRecord(@Query("id") String id, @Query("routine_id") String routine);

    @DELETE("rest/v1/care_routines")
    Call<ResponseBody> deleteRoutine(@Query("id") String id, @Query("pet_id") String pet);
}
