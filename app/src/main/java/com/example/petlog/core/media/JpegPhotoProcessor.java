package com.example.petlog.core.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.FutureTarget;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

/**
 * 갤러리에서 고른 사진을 업로드하기 좋게 줄여서 앱 캐시에 JPEG 로 저장한다.
 * Glide 가 사진의 회전 정보(EXIF)를 반영해 읽어 주므로 올린 사진이 옆으로 눕지 않는다.
 * 긴 변 1600px 이하, 품질 85 → 보통 한 장에 수백 KB. (작업 스레드에서만 호출)
 */
public final class JpegPhotoProcessor {

    private static final int MAX_SIDE = 1600;
    private static final int QUALITY = 85;

    private JpegPhotoProcessor() {}

    public static File compress(Context context, Uri source, String cacheDirectory) throws IOException {
        Context app = context.getApplicationContext();
        File dir = new File(app.getCacheDir(), cacheDirectory);
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Cannot create cache directory");
        }

        FutureTarget<Bitmap> image = Glide.with(app).asBitmap().load(source)
                .downsample(DownsampleStrategy.CENTER_INSIDE)
                .override(MAX_SIDE, MAX_SIDE)
                .submit();
        File out = new File(dir, UUID.randomUUID() + ".jpg");
        try {
            Bitmap bitmap = image.get();
            try (FileOutputStream stream = new FileOutputStream(out)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, stream)) {
                    throw new IOException("Cannot encode photo");
                }
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            out.delete();
            throw new IOException("Photo processing interrupted", e);
        } catch (Exception e) {
            out.delete();
            throw new IOException("Cannot process photo", e);
        } finally {
            Glide.with(app).clear(image);
        }
    }
}
