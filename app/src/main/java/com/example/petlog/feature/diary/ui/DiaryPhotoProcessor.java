package com.example.petlog.feature.diary.ui;

import android.content.Context;
import android.net.Uri;

import com.example.petlog.core.media.JpegPhotoProcessor;

import java.io.File;
import java.io.IOException;

final class DiaryPhotoProcessor {
    private static final String DIR = "diary_upload";

    private DiaryPhotoProcessor() {}

    static File compress(Context context, Uri source) throws IOException {
        return JpegPhotoProcessor.compress(context, source, DIR);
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
