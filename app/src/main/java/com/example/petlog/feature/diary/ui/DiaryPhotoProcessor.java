package com.example.petlog.feature.diary.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

/**
 * 갤러리에서 고른 사진을 업로드하기 좋게 줄여서 앱 캐시에 JPEG 로 저장한다.
 * Glide 가 사진의 회전 정보(EXIF)를 반영해 읽어 주므로 올린 사진이 옆으로 눕지 않는다.
 * 긴 변 1600px 이하, 품질 85 → 보통 한 장에 수백 KB. (작업 스레드에서만 호출)
 */
final class DiaryPhotoProcessor {

    private static final int MAX_SIDE = 1600;
    private static final int QUALITY = 85;
    private static final String DIR = "diary_upload";

    private DiaryPhotoProcessor() {}

    static File compress(Context context, Uri source) throws IOException {
        Context app = context.getApplicationContext();
        Bitmap bitmap;
        try {
            bitmap = Glide.with(app).asBitmap().load(source)
                    .downsample(DownsampleStrategy.CENTER_INSIDE)
                    .override(MAX_SIDE, MAX_SIDE)
                    .submit().get();
        } catch (Exception e) {
            throw new IllegalStateException("PHOTO: decode failed", e);
        }
        File dir = new File(app.getCacheDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create cache dir");
        File out = new File(dir, UUID.randomUUID() + ".jpg");
        try (FileOutputStream stream = new FileOutputStream(out)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, stream)) {
                throw new IllegalStateException("PHOTO: encode failed");
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            throw e;
        }
        return out;
    }

    /** 업로드가 끝났거나 화면을 닫을 때 줄여 둔 임시 파일을 지운다. */
    static void deleteQuietly(String path) {
        if (path == null) return;
        //noinspection ResultOfMethodCallIgnored
        new File(path).delete();
    }

    /** 앱을 다시 켰을 때 남아 있는 옛 임시 파일 정리. */
    static void clearAll(Context context) {
        File dir = new File(context.getApplicationContext().getCacheDir(), DIR);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
