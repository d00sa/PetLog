package com.example.petlog.feature.diary.data;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.UUID;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;

/** Retrofit 호출을 실행하고, 실패하면 서버 응답 원문 대신 상태/코드만 담은 예외를 던진다. (동기: 작업 스레드에서만 호출) */
final class DiaryHttp {

    static final class DiaryHttpException extends IOException {
        final int status;
        final String code;

        DiaryHttpException(int status, String code) {
            super("Database request failed (HTTP " + status + ", " + code + ")");
            this.status = status;
            this.code = code;
        }
    }

    private DiaryHttp() {}

    static <T> T execute(Call<T> call) throws IOException {
        Response<T> response = call.execute();
        if (!response.isSuccessful()) throw toException(response);
        T body = response.body();
        if (body == null && response.code() != 204) throw new IOException("Empty database response");
        return body;
    }

    /** 응답 본문이 필요 없는 요청(201/204 등). 실패하면 execute 와 같은 예외를 던진다. */
    static void executeVoid(Call<ResponseBody> call) throws IOException {
        Response<ResponseBody> response = call.execute();
        if (response.isSuccessful()) {
            try (ResponseBody body = response.body()) {
                // 본문은 쓰지 않고 닫기만 한다.
            }
            return;
        }
        throw toException(response);
    }

    private static DiaryHttpException toException(Response<?> response) {
        String code = "unknown";
        try (ResponseBody error = response.errorBody()) {
            if (error != null) {
                try {
                    JsonObject json = JsonParser.parseString(error.string()).getAsJsonObject();
                    if (json.has("code") && !json.get("code").isJsonNull()) {
                        code = json.get("code").getAsString();
                    } else if (json.has("statusCode") && !json.get("statusCode").isJsonNull()) {
                        code = json.get("statusCode").getAsString(); // Storage 오류 형식
                    }
                } catch (IOException | RuntimeException ignored) {
                    // 사용자 데이터가 포함될 수 있는 서버 원문은 화면/로그에 남기지 않는다.
                }
            }
        }
        return new DiaryHttpException(response.code(), code);
    }

    /** 테이블/컬럼/관계가 아직 없어서 난 오류인지 (마이그레이션 전 상태). */
    static boolean isMissing(IOException e) {
        if (!(e instanceof DiaryHttpException)) return false;
        DiaryHttpException h = (DiaryHttpException) e;
        return h.status == 404 || (h.status == 400 && h.code != null
                && (h.code.startsWith("PGRST") || h.code.equals("42703") || h.code.equals("42P01")));
    }

    static boolean isDuplicate(IOException e) {
        if (!(e instanceof DiaryHttpException)) return false;
        DiaryHttpException h = (DiaryHttpException) e;
        return "23505".equals(h.code) || h.status == 409;
    }

    static String requireUuid(String value) {
        return UUID.fromString(value).toString();
    }
}
