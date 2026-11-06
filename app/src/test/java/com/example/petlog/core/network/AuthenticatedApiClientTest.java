package com.example.petlog.core.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** 실제 서버 없이 요청별 인증 헤더 갱신과 외부 URL 차단을 검증합니다. */
public class AuthenticatedApiClientTest {
    private static final HttpUrl BASE = HttpUrl.get("https://example.supabase.co/");

    @Test
    public void readsCurrentTokenForEachRequestAndKeepsPublishableKey() throws IOException {
        AtomicReference<String> token = new AtomicReference<>("first");
        OkHttpClient baseClient = new OkHttpClient.Builder()
                .addInterceptor(chain -> chain.proceed(chain.request().newBuilder()
                        .header("apikey", "sb_publishable_test").build()))
                .build();
        OkHttpClient client = ApiClient.authenticatedClient(baseClient, BASE, token::get)
                .newBuilder().addInterceptor(chain -> new Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(ResponseBody.create("", null))
                        .build()).build();
        Request request = new Request.Builder().url(BASE.resolve("rest/v1/walks")).build();

        try (Response first = client.newCall(request).execute()) {
            assertEquals("Bearer first", first.request().header("Authorization"));
            assertEquals("sb_publishable_test", first.request().header("apikey"));
        }
        token.set("refreshed");
        try (Response next = client.newCall(request).execute()) {
            assertEquals("Bearer refreshed", next.request().header("Authorization"));
        }
    }

    @Test
    public void rejectsOtherOriginsBeforeReadingToken() {
        OkHttpClient client = ApiClient.authenticatedClient(new OkHttpClient(), BASE, () -> {
            fail("An off-project request must never read the access token.");
            return "";
        });
        Request request = new Request.Builder().url("https://other.example/rest/v1/walks").build();

        assertThrows(IOException.class, () -> client.newCall(request).execute());
    }
}
