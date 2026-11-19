package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.auth.data.AuthRepository;

/** 실패 원인을 사용자/팀원이 이해할 문구로 바꾼다. (서버 응답 원문은 노출하지 않는다) */
public final class DiaryErrors {

    private DiaryErrors() {}

    public static String userMessage(Exception e) {
        if (e instanceof AuthRepository.SignInRequiredException) {
            return "로그인이 필요해요. 앱을 다시 열어 로그인해 주세요.";
        }
        if (e instanceof DiaryHttp.DiaryHttpException) {
            DiaryHttp.DiaryHttpException http = (DiaryHttp.DiaryHttpException) e;
            if (http.status == 404) {
                return "일기 테이블이 아직 없어요. 관리자에게 일기 마이그레이션 적용을 요청해 주세요.";
            }
            if (http.status == 401 || http.status == 403) {
                return "일기를 볼 권한이 없어요. 다시 로그인해 주세요.";
            }
            return "일기를 불러오지 못했어요. (오류 " + http.status + ")";
        }
        return "일기를 불러오지 못했어요. 네트워크를 확인해 주세요.";
    }

    /** 저장/삭제 실패 문구. */
    public static String saveMessage(Exception e) {
        if (e instanceof AuthRepository.SignInRequiredException) {
            return "로그인이 필요해요. 앱을 다시 열어 로그인해 주세요.";
        }
        if (e instanceof DiaryHttp.DiaryHttpException) {
            DiaryHttp.DiaryHttpException http = (DiaryHttp.DiaryHttpException) e;
            if (http.status == 404) {
                return "사진 저장소(diary-photos)가 아직 없어요. 관리자에게 일기 마이그레이션 적용을 요청해 주세요.";
            }
            if (http.status == 401 || http.status == 403) {
                return "일기를 저장할 권한이 없어요. 관리자에게 일기 쓰기 권한(정책) 적용을 요청해 주세요.";
            }
            if ("DY001".equals(http.code)) {
                return "이 날의 일기가 이미 있어요. 일기는 하루에 한 편만 쓸 수 있어요.";
            }
            if (http.status == 413) {
                return "사진 용량이 너무 커요. 다른 사진을 골라 주세요.";
            }
            return "저장하지 못했어요. (오류 " + http.status + ")";
        }
        return "저장하지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.";
    }

    /** 삭제 실패 문구. */
    public static String deleteMessage(Exception e) {
        if (e instanceof AuthRepository.SignInRequiredException) {
            return "로그인이 필요해요. 앱을 다시 열어 로그인해 주세요.";
        }
        if (e instanceof DiaryHttp.DiaryHttpException) {
            DiaryHttp.DiaryHttpException http = (DiaryHttp.DiaryHttpException) e;
            if (http.status == 401 || http.status == 403) {
                return "일기를 지울 권한이 없어요. 관리자에게 일기 쓰기 권한(정책) 적용을 요청해 주세요.";
            }
            return "일기를 지우지 못했어요. (오류 " + http.status + ")";
        }
        return "일기를 지우지 못했어요. 네트워크를 확인해 주세요.";
    }
}
