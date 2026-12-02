package com.example.petlog.core.auth;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;

import com.example.petlog.BuildConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.ProviderException;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Supabase 액세스 토큰과 갱신 토큰을 Android Keystore 키로 암호화해 기기에 저장합니다. */
public final class SessionManager {
    private static final String KEY_ALIAS = "petlog.supabase.session";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final Object LOCK = new Object();

    private final AtomicFile file;

    public SessionManager(Context context) {
        // 기기 백업에서 세션 파일을 제외하고, 토큰 두 개를 한 번에 교체합니다.
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "supabase-session-v1"));
    }

    /** 파일이 없거나 무결성 검증 또는 복호화에 실패하면 null을 반환합니다. */
    public Session read() {
        synchronized (LOCK) {
            try {
                byte[] encrypted = file.readFully();
                if (encrypted.length <= IV_BYTES + TAG_BITS / 8) {
                    return null;
                }
                Cipher cipher = Cipher.getInstance(CIPHER);
                cipher.init(Cipher.DECRYPT_MODE, getKey(false),
                        new GCMParameterSpec(TAG_BITS, encrypted, 0, IV_BYTES));
                bindToProject(cipher);
                byte[] plaintext = cipher.doFinal(encrypted, IV_BYTES, encrypted.length - IV_BYTES);
                JSONObject json = new JSONObject(new String(plaintext, StandardCharsets.UTF_8));
                return new Session(json.getString("access_token"), json.getString("refresh_token"),
                        json.getLong("expires_at"));
            } catch (FileNotFoundException ignored) {
                return null;
            } catch (GeneralSecurityException | IOException | JSONException
                     | IllegalArgumentException | ProviderException ignored) {
                return null;
            }
        }
    }

    public void save(Session session) throws IOException, GeneralSecurityException, JSONException {
        synchronized (LOCK) {
            JSONObject json = new JSONObject()
                    .put("access_token", session.getAccessToken())
                    .put("refresh_token", session.getRefreshToken())
                    .put("expires_at", session.expiresAt);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, getKey(true));
            bindToProject(cipher);
            byte[] ciphertext = cipher.doFinal(json.toString().getBytes(StandardCharsets.UTF_8));
            byte[] iv = cipher.getIV();
            if (iv.length != IV_BYTES) {
                throw new GeneralSecurityException("Unexpected AES-GCM IV length");
            }
            // 파일 앞에 복호화에 필요한 IV를 저장합니다. 암호화 키는 Keystore에 보관합니다.
            byte[] encrypted = ByteBuffer.allocate(iv.length + ciphertext.length)
                    .put(iv).put(ciphertext).array();
            FileOutputStream output = file.startWrite();
            try {
                output.write(encrypted);
                file.finishWrite(output);
            } catch (IOException e) {
                file.failWrite(output);
                throw e;
            }
        }
    }

    public void clear() {
        synchronized (LOCK) {
            file.delete();
        }
    }

    private static void bindToProject(Cipher cipher) {
        // Supabase 프로젝트 URL을 바꾸면 이전 프로젝트의 세션 복원이 실패하도록 묶습니다.
        cipher.updateAAD(BuildConfig.SUPABASE_URL.getBytes(StandardCharsets.UTF_8));
    }

    private static SecretKey getKey(boolean create) throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);
        SecretKey existing = (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        if (existing != null) {
            return existing;
        }
        if (!create) {
            throw new GeneralSecurityException("Session key is unavailable");
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    public static final class Session {
        private final String accessToken;
        private final String refreshToken;
        private final long expiresAt;

        public Session(String accessToken, String refreshToken, long expiresAt) {
            if (accessToken == null || accessToken.isEmpty()
                    || refreshToken == null || refreshToken.isEmpty() || expiresAt <= 0) {
                throw new IllegalArgumentException("Invalid Supabase session");
            }
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresAt = expiresAt;
        }

        public String getAccessToken() {
            return accessToken;
        }

        public String getRefreshToken() {
            return refreshToken;
        }

        /** Reads display metadata from the access token already stored for this session. */
        public String getEmail() {
            JSONObject claims = readClaims();
            return claims == null ? null : claims.optString("email", null);
        }

        /** Identifies the local account. Server authorization still uses the verified token. */
        public UUID getUserId() {
            JSONObject claims = readClaims();
            if (claims == null) return null;
            try {
                return UUID.fromString(claims.getString("sub"));
            } catch (JSONException | IllegalArgumentException error) {
                return null;
            }
        }

        private JSONObject readClaims() {
            String[] parts = accessToken.split("\\.");
            if (parts.length != 3) return null;
            try {
                byte[] payload = Base64.decode(parts[1], Base64.URL_SAFE | Base64.NO_WRAP);
                return new JSONObject(new String(payload, StandardCharsets.UTF_8));
            } catch (JSONException | IllegalArgumentException error) {
                return null;
            }
        }

        public boolean isValidAt(long epochSeconds) {
            return expiresAt > epochSeconds;
        }
    }
}
