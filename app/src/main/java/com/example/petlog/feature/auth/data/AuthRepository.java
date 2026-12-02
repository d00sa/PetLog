package com.example.petlog.feature.auth.data;

import android.content.Context;
import android.util.Log;

import com.example.petlog.BuildConfig;
import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.core.auth.SessionManager.Session;
import com.example.petlog.core.network.ApiClient;
import com.example.petlog.feature.walk.ui.WalkRepository;
import com.google.gson.JsonParseException;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.ProviderException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;

/** 로그인, 세션 복원과 기능 API의 인증 요청을 한곳에서 관리합니다. */
public final class AuthRepository {
    public enum Result {
        SIGNED_IN, SIGN_IN_REQUIRED, NOT_CONFIGURED, NETWORK_ERROR, AUTH_ERROR, STORAGE_ERROR
    }

    private static final ExecutorService SESSION_EXECUTOR = Executors.newSingleThreadExecutor();
    // 화면과 여러 API 요청이 동시에 같은 갱신 토큰을 쓰지 않도록 세션 변경을 직렬화합니다.
    private static final Object SESSION_LOCK = new Object();
    private final Context appContext;
    private final SessionManager sessions;

    public AuthRepository(Context context) {
        appContext = context.getApplicationContext();
        sessions = new SessionManager(appContext);
    }

    public void restoreSession(Consumer<Result> callback) {
        SESSION_EXECUTOR.execute(() -> {
            Result result;
            synchronized (SESSION_LOCK) {
                Session session = sessions.read();
                if (isCurrent(session)) {
                    result = Result.SIGNED_IN;
                } else if (!isConfigured()) {
                    result = Result.NOT_CONFIGURED;
                } else {
                    result = refreshSession(session);
                }
            }
            callback.accept(result);
        });
    }

    public void signInWithGoogle(String idToken, String nonce, Consumer<Result> callback) {
        SESSION_EXECUTOR.execute(() -> {
            Result result;
            synchronized (SESSION_LOCK) {
                result = exchange(api -> api.signInWithGoogle(
                        new AuthApi.GoogleTokenRequest(idToken, nonce)), false);
            }
            callback.accept(result);
        });
    }

    public void signOut(Runnable callback) {
        SESSION_EXECUTOR.execute(() -> {
            synchronized (SESSION_LOCK) {
                sessions.clear();
            }
            callback.run();
        });
    }

    public void deleteAccount(Consumer<Boolean> callback) {
        UUID userId = getLocalUserId();
        SESSION_EXECUTOR.execute(() -> {
            if (userId == null || !deleteRemoteAccount(userId)) {
                callback.accept(false);
                return;
            }
            synchronized (SESSION_LOCK) {
                if (userId.equals(getLocalUserId())) {
                    sessions.clear();
                }
            }
            try {
                WalkRepository.deleteSavedRoutes(appContext, userId);
            } catch (IOException error) {
                Log.w("AuthRepository", "Unable to remove saved routes after account deletion.", error);
            }
            callback.accept(true);
        });
    }

    private boolean deleteRemoteAccount(UUID userId) {
        try {
            Response<Void> response = createAuthenticatedService(AuthApi.class, userId)
                    .deleteAccount().execute();
            try (ResponseBody error = response.errorBody()) {
                return response.code() == 204;
            }
        } catch (IOException | IllegalStateException error) {
            return false;
        }
    }

    /** 로그인 후 기능별 Retrofit API를 만들 때 사용하는 진입점입니다. */
    public <T> T createAuthenticatedService(Class<T> serviceClass) {
        return ApiClient.createAuthenticatedService(serviceClass, this::requireAccessToken);
    }

    public UUID getLocalUserId() {
        Session session = sessions.read();
        return session == null ? null : session.getUserId();
    }

    /** 기기에 저장한 사용자와 서버 요청을 보내는 사용자를 일치시킵니다. */
    public <T> T createAuthenticatedService(Class<T> serviceClass, UUID userId) {
        return ApiClient.createAuthenticatedService(serviceClass, () -> requireAccessToken(userId));
    }

    private String requireAccessToken() throws IOException {
        return requireAccessToken(null);
    }

    private String requireAccessToken(UUID expectedUser) throws IOException {
        // OkHttp 요청 스레드에서 최신 세션을 읽어, 먼저 끝난 요청이 갱신한 토큰을 재사용합니다.
        synchronized (SESSION_LOCK) {
            Session session = sessions.read();
            requireSameUser(session, expectedUser);
            if (!isCurrent(session)) {
                Result result = refreshSession(session);
                if (result == Result.SIGN_IN_REQUIRED) {
                    throw new SignInRequiredException();
                }
                if (result != Result.SIGNED_IN) {
                    throw new IOException("Supabase session refresh failed: " + result);
                }
                session = sessions.read();
                if (!isCurrent(session)) {
                    throw new IOException("The refreshed Supabase session is unavailable.");
                }
                requireSameUser(session, expectedUser);
            }
            return session.getAccessToken();
        }
    }

    private static void requireSameUser(Session session, UUID expectedUser)
            throws SignInRequiredException {
        if (expectedUser != null && (session == null || !expectedUser.equals(session.getUserId()))) {
            throw new SignInRequiredException();
        }
    }

    private Result refreshSession(Session session) {
        if (session == null) {
            return Result.SIGN_IN_REQUIRED;
        }
        return exchange(api -> api.refreshSession(
                new AuthApi.RefreshTokenRequest(session.getRefreshToken())), true);
    }

    private static boolean isCurrent(Session session) {
        return session != null && session.isValidAt(Instant.now().getEpochSecond());
    }

    public static final class SignInRequiredException extends IOException {
        private SignInRequiredException() {
            super("A Supabase session is required.");
        }
    }

    private static boolean isConfigured() {
        return !BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()
                && BuildConfig.SUPABASE_URL.startsWith("https://")
                && !BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty();
    }

    private Result exchange(Function<AuthApi, Call<AuthApi.TokenResponse>> request,
                            boolean refreshing) {
        if (!isConfigured()) {
            return Result.NOT_CONFIGURED;
        }
        AuthApi api;
        try {
            // 토큰 교환과 갱신에는 사용자 토큰을 요구하지 않는 기본 클라이언트를 사용합니다.
            api = ApiClient.createService(AuthApi.class);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.NOT_CONFIGURED;
        }

        Session session;
        try {
            long requestedAt = Instant.now().getEpochSecond();
            Response<AuthApi.TokenResponse> response = request.apply(api).execute();
            if (!response.isSuccessful()) {
                try (ResponseBody error = response.errorBody()) {
                    if (refreshing && isRejectedRefresh(response.code(), error)) {
                        sessions.clear();
                        return Result.SIGN_IN_REQUIRED;
                    }
                }
                return Result.AUTH_ERROR;
            }

            AuthApi.TokenResponse body = response.body();
            if (body == null) {
                return Result.AUTH_ERROR;
            }
            long expiresAt = body.expiresAt > 0 ? body.expiresAt : requestedAt + body.expiresIn;
            session = new Session(body.accessToken, body.refreshToken, expiresAt);
            if (!session.isValidAt(Instant.now().getEpochSecond())) {
                return Result.AUTH_ERROR;
            }
        } catch (IOException e) {
            return Result.NETWORK_ERROR;
        } catch (IllegalArgumentException | JsonParseException e) {
            return Result.AUTH_ERROR;
        }

        try {
            sessions.save(session);
            return Result.SIGNED_IN;
        } catch (IOException | GeneralSecurityException | JSONException | ProviderException e) {
            return Result.STORAGE_ERROR;
        }
    }

    private static boolean isRejectedRefresh(int status, ResponseBody error) throws IOException {
        // 서버가 세션을 명시적으로 거부했을 때만 지워 일시적인 장애에서도 재시도할 수 있게 합니다.
        if ((status != 400 && status != 401 && status != 403) || error == null) {
            return false;
        }
        try {
            switch (new JSONObject(error.string()).optString("code")) {
                case "refresh_token_not_found":
                case "refresh_token_already_used":
                case "session_not_found":
                case "session_expired":
                case "user_not_found":
                case "user_banned":
                    return true;
                default:
                    return false;
            }
        } catch (JSONException e) {
            return false;
        }
    }
}
