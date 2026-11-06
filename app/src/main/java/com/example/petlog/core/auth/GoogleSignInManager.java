package com.example.petlog.core.auth;

import android.app.Activity;
import android.content.MutableContextWrapper;
import android.os.CancellationSignal;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.example.petlog.BuildConfig;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/** Android 계정 선택 화면을 열고 Supabase 교환에 사용할 Google ID 토큰을 전달합니다. */
public final class GoogleSignInManager {
    public interface Callback {
        void onToken(String idToken, String nonce);
        void onCancelled();
        void onNoCredential();
        void onError();
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    public void signIn(Activity activity, CancellationSignal cancellation, Callback callback) {
        // 로그인 시도마다 nonce를 생성합니다. Google에는 해시를, Supabase에는 원본을 전달합니다.
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(
                BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashNonce(nonce)).build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(option).build();

        // 계정 선택 UI에는 현재 Activity를 전달하고 결과는 UI 스레드에서 받습니다.
        CredentialManager.create(activity.getApplicationContext()).getCredentialAsync(
                new MutableContextWrapper(activity), request, cancellation,
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        if (!cancellation.isCanceled()) {
                            handleCredential(result.getCredential(), nonce, callback);
                        }
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException error) {
                        if (cancellation.isCanceled()) {
                            return;
                        }
                        if (error instanceof GetCredentialCancellationException) {
                            callback.onCancelled();
                        } else if (error instanceof NoCredentialException) {
                            callback.onNoCredential();
                        } else {
                            callback.onError();
                        }
                    }
                });
    }

    private static void handleCredential(Credential credential, String nonce, Callback callback) {
        if (!(credential instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            callback.onError();
            return;
        }

        String token;
        try {
            token = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
        } catch (Exception e) {
            // Kotlin SDK의 파싱 예외는 Java 메서드 선언에 표시되지 않습니다.
            callback.onError();
            return;
        }
        if (token.isEmpty()) {
            callback.onError();
        } else {
            callback.onToken(token, nonce);
        }
    }

    static String hashNonce(String nonce) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(nonce.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[digest.length * 2];
            String digits = "0123456789abcdef";
            for (int i = 0; i < digest.length; i++) {
                hex[2 * i] = digits.charAt((digest[i] & 0xff) >>> 4);
                hex[2 * i + 1] = digits.charAt(digest[i] & 0x0f);
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
