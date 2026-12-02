package com.example.petlog.feature.auth.data;

import com.google.gson.annotations.SerializedName;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;

/** Supabase Auth의 ID 토큰 교환과 세션 갱신 요청을 정의합니다. */
public interface AuthApi {
    @POST("auth/v1/token?grant_type=id_token")
    Call<TokenResponse> signInWithGoogle(@Body GoogleTokenRequest request);

    @POST("auth/v1/token?grant_type=refresh_token")
    Call<TokenResponse> refreshSession(@Body RefreshTokenRequest request);

    @POST("functions/v1/delete-account")
    Call<Void> deleteAccount();

    final class GoogleTokenRequest {
        private final String provider = "google";
        @SerializedName("id_token")
        private final String idToken;
        // Supabase는 이 원본을 해시해 Google ID 토큰의 nonce와 대조합니다.
        private final String nonce;

        GoogleTokenRequest(String idToken, String nonce) {
            this.idToken = idToken;
            this.nonce = nonce;
        }
    }

    final class RefreshTokenRequest {
        @SerializedName("refresh_token")
        private final String refreshToken;

        RefreshTokenRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    final class TokenResponse {
        @SerializedName("access_token")
        String accessToken;
        @SerializedName("refresh_token")
        String refreshToken;
        @SerializedName("expires_at")
        long expiresAt;
        @SerializedName("expires_in")
        long expiresIn;
    }
}
