package com.example.petlog.feature.auth.data;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.IOException;

import okhttp3.Request;
import okio.Buffer;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/** 네트워크 요청을 보내지 않고 Supabase 인증 경로와 JSON 본문을 검증합니다. */
public class AuthApiTest {
    private final AuthApi api = new Retrofit.Builder()
            .baseUrl("https://example.supabase.co/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApi.class);

    @Test
    public void googleExchangeSendsIdTokenAndRawNonce() throws IOException {
        Request request = api.signInWithGoogle(
                new AuthApi.GoogleTokenRequest("test-id-token", "raw-nonce")).request();

        assertEquals("POST", request.method());
        assertEquals("/auth/v1/token", request.url().encodedPath());
        assertEquals("id_token", request.url().queryParameter("grant_type"));
        JsonObject body = readBody(request);
        assertEquals("google", body.get("provider").getAsString());
        assertEquals("test-id-token", body.get("id_token").getAsString());
        assertEquals("raw-nonce", body.get("nonce").getAsString());
    }

    @Test
    public void refreshSendsStoredRefreshToken() throws IOException {
        Request request = api.refreshSession(
                new AuthApi.RefreshTokenRequest("test-refresh-token")).request();

        assertEquals("POST", request.method());
        assertEquals("/auth/v1/token", request.url().encodedPath());
        assertEquals("refresh_token", request.url().queryParameter("grant_type"));
        assertEquals("test-refresh-token", readBody(request).get("refresh_token").getAsString());
    }

    private static JsonObject readBody(Request request) throws IOException {
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        return JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
    }
}
