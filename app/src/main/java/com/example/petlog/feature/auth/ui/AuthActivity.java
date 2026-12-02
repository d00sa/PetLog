package com.example.petlog.feature.auth.ui;

import android.app.AlarmManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.petlog.BuildConfig;
import com.example.petlog.MainActivity;
import com.example.petlog.R;
import com.example.petlog.core.auth.GoogleSignInManager;
import com.example.petlog.core.auth.PrivacyConsent;
import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.feature.care.notifications.CareGoalWorker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** 앱 실행 시 세션 상태를 표시하고 Google 계정 선택 화면을 시작합니다. */
public final class AuthActivity extends AppCompatActivity {
    private final GoogleSignInManager googleSignIn = new GoogleSignInManager();
    private AuthViewModel viewModel;
    private CancellationSignal credentialRequest;
    private boolean launchGoogleAfterConsent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);
        findViewById(R.id.authPrivacyPolicy).setOnClickListener(view -> PrivacyPolicy.show(this));
        requestExactAlarmOnFirstLaunch();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.authRoot), (view, insets) -> {
            Insets safeArea = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom);
            return insets;
        });

        View googleButton = findViewById(R.id.googleSignIn);
        View progress = findViewById(R.id.authProgress);
        TextView message = findViewById(R.id.authMessage);

        // 인증 설정이 전부 비어 있는 디버그 빌드에서는 서버 요청 없이 기능 화면을 엽니다.
        if (BuildConfig.LOCAL_PREVIEW) {
            progress.setVisibility(View.GONE);
            message.setText(R.string.auth_preview_message);
            message.setVisibility(View.VISIBLE);
            View previewButton = findViewById(R.id.openLocalPreview);
            previewButton.setVisibility(View.VISIBLE);
            previewButton.setOnClickListener(view -> openMain());
            return;
        }

        if (PrivacyConsent.isAccepted(this)) {
            connectAuthentication(false);
            return;
        }

        progress.setVisibility(View.GONE);
        googleButton.setVisibility(View.VISIBLE);
        googleButton.setOnClickListener(view -> showPrivacyConsent(true));
        if (new SessionManager(this).read() != null) {
            showPrivacyConsent(false);
        }
    }

    private void showPrivacyConsent(boolean signInAfterConsent) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.auth_privacy_title)
                .setMessage(R.string.auth_privacy_notice)
                .setNegativeButton(R.string.auth_privacy_cancel, null)
                .setPositiveButton(R.string.auth_privacy_accept, (dialog, which) -> {
                    PrivacyConsent.accept(this);
                    connectAuthentication(signInAfterConsent);
                })
                .show();
    }

    private void connectAuthentication(boolean signInAfterConsent) {
        View googleButton = findViewById(R.id.googleSignIn);
        View retryButton = findViewById(R.id.retrySession);
        View progress = findViewById(R.id.authProgress);
        TextView message = findViewById(R.id.authMessage);

        launchGoogleAfterConsent = signInAfterConsent;
        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        googleButton.setOnClickListener(view -> signIn());
        retryButton.setOnClickListener(view -> viewModel.restoreSession());
        viewModel.getState().observe(this, state -> {
            if (state.mode == AuthViewModel.Mode.SIGNED_IN && !isFinishing()) {
                openMain();
                return;
            }
            boolean selectingAccount = state.mode == AuthViewModel.Mode.CHOOSING_ACCOUNT;
            googleButton.setVisibility(state.mode == AuthViewModel.Mode.LOGIN || selectingAccount
                    ? View.VISIBLE : View.GONE);
            googleButton.setEnabled(!selectingAccount);
            googleButton.setAlpha(selectingAccount ? 0.6f : 1f);
            retryButton.setVisibility(state.mode == AuthViewModel.Mode.RETRY_RESTORE
                    ? View.VISIBLE : View.GONE);
            progress.setVisibility(state.mode == AuthViewModel.Mode.BUSY ? View.VISIBLE : View.GONE);
            message.setVisibility(state.message == 0 ? View.GONE : View.VISIBLE);
            if (state.message != 0) {
                message.setText(state.message);
            }
            if (launchGoogleAfterConsent && state.mode != AuthViewModel.Mode.BUSY) {
                launchGoogleAfterConsent = false;
                if (state.mode == AuthViewModel.Mode.LOGIN && !isFinishing()) signIn();
            }
        });
    }

    private void requestExactAlarmOnFirstLaunch() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;

        SharedPreferences preferences = getSharedPreferences("notification_permissions", MODE_PRIVATE);
        if (preferences.getBoolean("exact_alarm_requested", false)) return;

        AlarmManager alarms = getSystemService(AlarmManager.class);
        if (!alarms.canScheduleExactAlarms()) {
            Intent settings = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", getPackageName(), null));
            try {
                startActivity(settings);
            } catch (ActivityNotFoundException ignored) {
                // Some Android builds do not expose a settings screen for exact alarms.
            }
        }
        preferences.edit().putBoolean("exact_alarm_requested", true).apply();
    }

    private void openMain() {
        Intent main = new Intent(this, MainActivity.class);
        if (CareGoalWorker.OPEN_CARE.equals(getIntent().getAction())) {
            main.setAction(CareGoalWorker.OPEN_CARE);
        }
        startActivity(main);
        finish();
    }

    private void signIn() {
        if (!viewModel.beginGoogleSignIn()) {
            return;
        }
        credentialRequest = new CancellationSignal();
        googleSignIn.signIn(this, credentialRequest, new GoogleSignInManager.Callback() {
            @Override
            public void onToken(String idToken, String nonce) {
                credentialRequest = null;
                viewModel.onGoogleToken(idToken, nonce);
            }

            @Override
            public void onCancelled() {
                credentialRequest = null;
                viewModel.endGoogleSignIn(0);
            }

            @Override
            public void onNoCredential() {
                credentialRequest = null;
                viewModel.endGoogleSignIn(R.string.auth_no_google_account);
            }

            @Override
            public void onError() {
                credentialRequest = null;
                viewModel.endGoogleSignIn(R.string.auth_google_error);
            }
        });
    }

    @Override
    protected void onDestroy() {
        // 화면이 닫히거나 재생성될 때 이전 Activity의 계정 선택 요청을 정리합니다.
        if (credentialRequest != null) {
            credentialRequest.cancel();
            viewModel.endGoogleSignIn(0);
        }
        super.onDestroy();
    }
}
