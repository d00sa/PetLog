package com.example.petlog.feature.auth.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.petlog.R;
import com.example.petlog.feature.auth.data.AuthRepository;

/** 세션 복원과 Google 로그인 결과를 화면 상태로 변환합니다. */
public final class AuthViewModel extends AndroidViewModel {
    enum Mode { BUSY, CHOOSING_ACCOUNT, LOGIN, RETRY_RESTORE, UNAVAILABLE, SIGNED_IN }

    static final class State {
        final Mode mode;
        @StringRes final int message;

        State(Mode mode, @StringRes int message) {
            this.mode = mode;
            this.message = message;
        }
    }

    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final AuthRepository repository;

    public AuthViewModel(@NonNull Application application) {
        super(application);
        repository = new AuthRepository(application);
        restoreSession();
    }

    LiveData<State> getState() {
        return state;
    }

    void restoreSession() {
        state.setValue(new State(Mode.BUSY, 0));
        repository.restoreSession(result -> publishResult(result, true));
    }

    boolean beginGoogleSignIn() {
        // 계정 선택 또는 토큰 교환 중에는 추가 로그인 요청을 시작하지 않습니다.
        if (!isMode(Mode.LOGIN)) {
            return false;
        }
        state.setValue(new State(Mode.CHOOSING_ACCOUNT, 0));
        return true;
    }

    void onGoogleToken(String idToken, String nonce) {
        if (isMode(Mode.CHOOSING_ACCOUNT)) {
            state.setValue(new State(Mode.BUSY, 0));
            repository.signInWithGoogle(idToken, nonce, result -> publishResult(result, false));
        }
    }

    void endGoogleSignIn(@StringRes int message) {
        if (isMode(Mode.CHOOSING_ACCOUNT)) {
            state.setValue(new State(Mode.LOGIN, message));
        }
    }

    private boolean isMode(Mode mode) {
        State current = state.getValue();
        return current != null && current.mode == mode;
    }

    private void publishResult(AuthRepository.Result result, boolean restoring) {
        // 복원 오류는 세션 갱신 재시도로, 신규 로그인 오류는 계정 재선택으로 연결합니다.
        Mode errorMode = restoring ? Mode.RETRY_RESTORE : Mode.LOGIN;
        State next;
        switch (result) {
            case SIGNED_IN:
                next = new State(Mode.SIGNED_IN, 0);
                break;
            case SIGN_IN_REQUIRED:
                next = new State(Mode.LOGIN, 0);
                break;
            case NOT_CONFIGURED:
                next = new State(Mode.UNAVAILABLE, R.string.auth_not_configured);
                break;
            case NETWORK_ERROR:
                next = new State(errorMode, R.string.auth_network_error);
                break;
            case STORAGE_ERROR:
                next = new State(errorMode, R.string.auth_storage_error);
                break;
            default:
                next = new State(errorMode,
                        restoring ? R.string.auth_restore_error : R.string.auth_exchange_error);
                break;
        }
        // Repository의 백그라운드 결과를 LiveData를 통해 UI 스레드로 전달합니다.
        state.postValue(next);
    }
}
