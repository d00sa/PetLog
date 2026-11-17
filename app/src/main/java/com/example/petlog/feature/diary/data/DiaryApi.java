package com.example.petlog.feature.diary.data;

import com.google.gson.JsonObject;

import java.util.List;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.HTTP;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

/** 일기 화면이 쓰는 Supabase 요청 목록 (pets, diaries, diary_photos, walks, care_*, Storage). */
public interface DiaryApi {

    String DIARY_COLUMNS = "id,pet_id,entry_date,title,content,photo_path";

    @GET("auth/v1/user")
    Call<JsonObject> user();

    /** 내 반려견 중 가장 먼저 등록한 한 마리. */
    @GET("rest/v1/pets?select=id,name&order=created_at.asc,id.asc&limit=1")
    Call<List<DiaryRows.PetRow>> firstPet(@Query("owner_id") String owner);

    // ---------- 조회 ----------

    /** 기간 안의 일기 + 사진 목록(diary_photos). diary_photos 테이블이 없으면 실패하므로 아래 Plain 으로 다시 시도한다. */
    @GET("rest/v1/diaries?select=id,pet_id,entry_date,title,content,photo_path,diary_photos(storage_path,is_cover,sort_order)&order=entry_date.asc,created_at.asc")
    Call<List<DiaryRows.DiaryRow>> diaries(@Query("pet_id") String pet,
                                           @Query("entry_date") List<String> dates);

    @GET("rest/v1/diaries?select=id,pet_id,entry_date,title,content,photo_path&order=entry_date.asc,created_at.asc")
    Call<List<DiaryRows.DiaryRow>> diariesPlain(@Query("pet_id") String pet,
                                                @Query("entry_date") List<String> dates);

    /** 일기 한 건을 id 로 조회 (지울 사진 경로를 알아내는 용도). */
    @GET("rest/v1/diaries?select=id,pet_id,entry_date,title,content,photo_path,diary_photos(storage_path,is_cover,sort_order)")
    Call<List<DiaryRows.DiaryRow>> diaryById(@Query("id") String id, @Query("pet_id") String pet);

    @GET("rest/v1/diaries?select=id,pet_id,entry_date,title,content,photo_path")
    Call<List<DiaryRows.DiaryRow>> diaryByIdPlain(@Query("id") String id, @Query("pet_id") String pet);

    /** 산책. elapsed_ms 컬럼이 없는 DB 에서는 walksLegacy 를 쓴다. */
    @GET("rest/v1/walks?select=id,started_at,ended_at,elapsed_ms,distance_m&order=started_at.asc")
    Call<List<DiaryRows.WalkRow>> walks(@Query("pet_id") String pet,
                                        @Query("started_at") List<String> range);

    @GET("rest/v1/walks?select=id,started_at,ended_at,distance_m&order=started_at.asc")
    Call<List<DiaryRows.WalkRow>> walksLegacy(@Query("pet_id") String pet,
                                              @Query("started_at") List<String> range);

    /** 케어 루틴 수행 기록. 루틴을 통해 반려견을 걸러낸다(!inner). */
    @GET("rest/v1/care_records?select=id,routine_id,performed_on,care_routines!inner(title,category,pet_id)&order=performed_at.asc,id.asc")
    Call<List<DiaryRows.CareRecordRow>> careRecords(@Query("care_routines.pet_id") String pet,
                                                    @Query("performed_on") List<String> dates);

    /** 케어 일정(예정 + 완료). */
    @GET("rest/v1/care_schedules?select=id,title,category,scheduled_at,completed_at&order=scheduled_at.asc")
    Call<List<DiaryRows.ScheduleRow>> careSchedules(@Query("pet_id") String pet,
                                                    @Query("scheduled_at") List<String> range);

    // ---------- 일기 쓰기 ----------

    @Headers("Prefer: return=minimal")
    @POST("rest/v1/diaries")
    Call<ResponseBody> insertDiary(@Body RequestBody body);

    @Headers("Prefer: return=minimal")
    @PATCH("rest/v1/diaries")
    Call<ResponseBody> updateDiary(@Query("id") String id, @Query("pet_id") String pet,
                                   @Body RequestBody body);

    @Headers("Prefer: return=minimal")
    @DELETE("rest/v1/diaries")
    Call<ResponseBody> deleteDiary(@Query("id") String id, @Query("pet_id") String pet);

    @Headers("Prefer: return=minimal")
    @DELETE("rest/v1/diary_photos")
    Call<ResponseBody> deletePhotoRows(@Query("diary_id") String diary);

    @Headers("Prefer: return=minimal")
    @POST("rest/v1/diary_photos")
    Call<ResponseBody> insertPhotoRows(@Body RequestBody body);

    // ---------- Storage ----------

    /** 사진 올리기. path 는 "{pet_id}/{날짜}/{uuid}.jpg" 처럼 슬래시를 그대로 둔다. */
    @POST("storage/v1/object/{bucket}/{path}")
    Call<ResponseBody> uploadPhoto(@Path("bucket") String bucket,
                                   @Path(value = "path", encoded = true) String path,
                                   @Body RequestBody file);

    /** 사진 지우기. body: {"prefixes":[...]} */
    @HTTP(method = "DELETE", path = "storage/v1/object/{bucket}", hasBody = true)
    Call<ResponseBody> deletePhotos(@Path("bucket") String bucket, @Body RequestBody body);

    /** 비공개 버킷의 사진을 잠깐 열 수 있는 주소를 한꺼번에 발급. body: {"expiresIn":3600,"paths":[...]} */
    @POST("storage/v1/object/sign/{bucket}")
    Call<List<DiaryRows.SignedRow>> signPhotos(@Path("bucket") String bucket,
                                               @Body JsonObject body);
}
