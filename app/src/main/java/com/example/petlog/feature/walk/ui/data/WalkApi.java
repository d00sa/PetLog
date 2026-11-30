package com.example.petlog.feature.walk.ui.data;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.List;

import okhttp3.RequestBody;
import retrofit2.http.GET;
import retrofit2.http.Headers;
import retrofit2.http.DELETE;
import retrofit2.http.Query;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;
public interface WalkApi {
    @POST("rest/v1/rpc/save_walk_with_pets_v2")
    Call<JsonPrimitive> saveWalkWithPetsV2(@Body RequestBody body);

    // 로그인한 사용자의 정보를 조회
    // 응답의 id를 반려견 조회용 owner_id로 사용
    @GET("auth/v1/user")
    Call<JsonObject> getCurrentUser();

    // 해당 사용자가 소유한 반려견의 ID와 이름을 조회
    // ownerFilter에는 "eq.사용자UUID" 형식으로 전달
    @GET("rest/v1/pets?select=id,name,breed,species,breed_size,stride_length_cm,weight_kg,profile_image_path"
            + "&order=created_at.asc")
    Call<List<JsonObject>> getPets(
            @Query("owner_id") String ownerFilter
    );

    @GET("rest/v1/walks?select=id,started_at,ended_at,elapsed_ms,distance_m,"
            + "participant:walk_pets!walk_pets_walk_id_fkey()&order=id.asc&limit=100")
    Call<List<JsonObject>> getStatsPage(@Query("owner_id") String owner, @Query("and") String period,
            @Query("participant.pet_id") String participant, @Query("or") String membership,
            @Query("id") String afterId);

    // 해당 반려견의 산책 기록을 최근 시작 시각 순서로 조회
    // 목록에 표시할 정보만 가져오고, 경로 좌표는 이후 상세 조회에서 가져옴
    // 목록에서 실제 측정한 경과 시간도 사용할 수 있도록 elapsed_ms 조회
    // 목록에서 이동 거리도 표시할 수 있도록 distance_m을 함께 조회
    @GET("rest/v1/walks?select=id,started_at,ended_at,elapsed_ms,distance_m,"
            + "walk_pets!walk_pets_walk_id_fkey!inner(pet_id)"
            + "&order=started_at.desc,id.desc&limit=20")
    Call<List<JsonObject>> getWalks(
            // "eq.반려견UUID"를 전달하여 해당 반려견의 기록만 조회
            @Query("walk_pets.pet_id") String petFilter
    );

    // 반려견 연결 여부와 관계없이 소유자의 최근 산책을 조회한다.
    @GET("rest/v1/walks?select=id,pet_id,started_at,ended_at,elapsed_ms,distance_m"
            + "&order=started_at.desc,id.desc&limit=20")
    Call<List<JsonObject>> getWalksByOwner(@Query("owner_id") String ownerFilter);

    // 산책 경로와 참여 반려견의 이름·추정값을 같은 응답에서 조회한다.
    @GET("rest/v1/walks?select=id,route,"
            + "walk_pets!walk_pets_walk_id_fkey(pet_id,est_steps,est_kcal,pet:pets!walk_pets_pet_id_fkey(name))"
            + "&limit=1")
    Call<List<JsonObject>> getWalkRoute(
            // "eq.산책기록UUID" 형식으로 전달
            @Query("id") String recordFilter
    );

    // "eq.산책기록UUID"로 사용자가 선택한 기록 한 건만 지정
    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/walks?select=id")
    Call<List<JsonObject>> deleteWalk(@Query("id") String recordFilter);
}
