
package com.example.petlog.core.network;

import com.example.petlog.BuildConfig;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public final class ApiClient {

    @FunctionalInterface
    public interface AccessTokenProvider {
        String requireAccessToken() throws IOException;
    }

    private static volatile Retrofit retrofit;

    private ApiClient() {
        // 인스턴스 생성 방지
    }

    public static Retrofit getClient() {
        if (retrofit == null) {
            synchronized (ApiClient.class) {
                if (retrofit == null) {
                    retrofit = createClient();
                }
            }
        }
        return retrofit;
    }

    private static Retrofit createClient() {

        String url = BuildConfig.SUPABASE_URL;
        String key = BuildConfig.SUPABASE_PUBLISHABLE_KEY;

        if (url.isEmpty() || key.isEmpty()) {
            throw new IllegalStateException(
                    "Supabase 설정값이 없습니다."
            );
        }

        if (!url.startsWith("https://")) {
            throw new IllegalStateException(
                    "Supabase URL은 HTTPS여야 합니다."
            );
        }

        if (!url.endsWith("/")) {
            url += "/";
        }

        OkHttpClient httpClient = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    okhttp3.Request request = chain.request()
                            .newBuilder()
                            .header("apikey", key)
                            .header("Accept", "application/json")
                            .build();

                    return chain.proceed(request);
                })
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();

        return new Retrofit.Builder()
                .baseUrl(url)
                .client(httpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build();
    }

    public static <T> T createService(Class<T> serviceClass) {
        return getClient().create(serviceClass);
    }

    /** 기본 Supabase 클라이언트의 설정을 재사용하고 요청마다 사용자 액세스 토큰을 붙입니다. */
    public static <T> T createAuthenticatedService(Class<T> serviceClass,
                                                    AccessTokenProvider tokens) {
        Retrofit client = getClient();
        OkHttpClient httpClient = authenticatedClient(
                (OkHttpClient) client.callFactory(), client.baseUrl(), tokens);
        return client.newBuilder().client(httpClient).build().create(serviceClass);
    }

    static OkHttpClient authenticatedClient(OkHttpClient client, HttpUrl baseUrl,
                                            AccessTokenProvider tokens) {
        // 외부 URL이나 리디렉션을 통해 사용자 토큰이 다른 서버로 전송되는 경로를 막습니다.
        return client.newBuilder()
                .followRedirects(false)
                .addInterceptor(chain -> {
                    Request request = chain.request();
                    HttpUrl url = request.url();
                    if (!url.scheme().equals(baseUrl.scheme()) || !url.host().equals(baseUrl.host())
                            || url.port() != baseUrl.port()) {
                        throw new IOException("Authenticated requests must use the configured Supabase origin.");
                    }
                    return chain.proceed(request.newBuilder()
                            .header("Authorization", "Bearer " + tokens.requireAccessToken())
                            .build());
                })
                .build();
    }
}
