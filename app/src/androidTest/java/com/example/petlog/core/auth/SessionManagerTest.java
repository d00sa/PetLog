package com.example.petlog.core.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.petlog.core.auth.SessionManager.Session;
import com.example.petlog.feature.auth.data.AuthRepository;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 기기의 Keystore로 세션을 복원하고 변조된 파일을 거부하는지 검증합니다. */
@RunWith(AndroidJUnit4.class)
public class SessionManagerTest {
    @Test
    public void sessionPersistsAndRejectsTamperedCiphertext() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File storage = Files.createTempDirectory(app.getCacheDir().toPath(), "session-test").toFile();
        Context isolated = new ContextWrapper(app) {
            @Override
            public File getNoBackupFilesDir() {
                return storage;
            }
        };
        SessionManager manager = new SessionManager(isolated);
        try {
            assertNull(manager.read());
            manager.save(new Session("first-access", "first-refresh", 1000));
            manager.save(new Session("next-access", "next-refresh", 2000));

            Session restored = new SessionManager(isolated).read();
            assertNotNull(restored);
            assertEquals("next-access", restored.getAccessToken());
            assertEquals("next-refresh", restored.getRefreshToken());
            assertTrue(restored.isValidAt(1999));
            assertFalse(restored.isValidAt(2000));

            File[] files = storage.listFiles();
            assertNotNull(files);
            assertEquals(1, files.length);
            byte[] ciphertext = Files.readAllBytes(files[0].toPath());
            ciphertext[ciphertext.length - 1] ^= 1;
            Files.write(files[0].toPath(), ciphertext);
            assertNull(manager.read());

            manager.save(new Session("test.eyJlbWFpbCI6InBldEBleGFtcGxlLmNvbSJ9.sig", "refresh", 3000));
            assertEquals("pet@example.com", manager.read().getEmail());
            CountDownLatch signedOut = new CountDownLatch(1);
            new AuthRepository(isolated).signOut(signedOut::countDown);
            assertTrue(signedOut.await(5, TimeUnit.SECONDS));
            assertNull(manager.read());
        } finally {
            manager.clear();
            Files.delete(storage.toPath());
        }
    }
}
