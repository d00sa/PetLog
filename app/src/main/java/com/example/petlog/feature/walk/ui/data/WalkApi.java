package com.example.petlog.feature.walk.ui.data;

import com.google.gson.JsonObject;

import java.util.List;

import retrofit2.http.GET;
import retrofit2.http.DELETE;
import retrofit2.http.HEAD;
import retrofit2.http.Query;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.Headers;
import retrofit2.http.POST;
public interface WalkApi {
    // 저장한 행의 내용은 응답으로 받지 않음
    @Headers("Prefer: return=minimal")

    // walks 테이블에 새 기록을 추가하는 요청
    @POST("rest/v1/walks")
    Call<Void> createWalk(
            // 저장할 컬럼과 값을 JSON으로 전달
            @Body JsonObject body
    );

    // 로그인한 사용자의 정보를 조회
    // 응답의 id를 반려견 조회용 owner_id로 사용
    @GET("auth/v1/user")
    Call<JsonObject> getCurrentUser();

    // 해당 사용자가 소유한 반려견의 ID와 이름을 조회
    // ownerFilter에는 "eq.사용자UUID" 형식으로 전달
    @GET("rest/v1/pets?select=id,name&order=created_at.asc")
    Call<List<JsonObject>> getPets(
            @Query("owner_id") String ownerFilter
    );

    @Headers("Prefer: count=exact")
    @HEAD("rest/v1/walks?select=id")
    Call<Void> countWalks(@Query("pet_id") String petFilter,
                          @Query("and") String dateFilter);

    // 해당 반려견의 산책 기록을 최근 시작 시각 순서로 조회
    // 목록에 표시할 정보만 가져오고, 경로 좌표는 이후 상세 조회에서 가져옴
    // 목록에서 실제 측정한 경과 시간도 사용할 수 있도록 elapsed_ms 조회
    // 목록에서 이동 거리도 표시할 수 있도록 distance_m을 함께 조회
    @GET("rest/v1/walks?select=id,pet_id,started_at,ended_at,elapsed_ms,distance_m&order=started_at.desc&limit=20")
    Call<List<JsonObject>> getWalks(
            // "eq.반려견UUID"를 전달하여 해당 반려견의 기록만 조회
            @Query("pet_id") String petFilter
    );

    // 선택한 산책 기록 한 건의 ID와 이동 경로만 조회
    @GET("rest/v1/walks?select=id,route&limit=1")
    Call<List<JsonObject>> getWalkRoute(
            // "eq.산책기록UUID" 형식으로 전달
            @Query("id") String recordFilter
    );

    // "eq.산책기록UUID"로 사용자가 선택한 기록 한 건만 지정
    @Headers("Prefer: return=representation")
    @DELETE("rest/v1/walks?select=id")
    Call<List<JsonObject>> deleteWalk(@Query("id") String recordFilter);
}
