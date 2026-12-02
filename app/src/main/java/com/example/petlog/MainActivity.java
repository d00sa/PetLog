package com.example.petlog;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.petlog.core.auth.PrivacyConsent;
import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.core.auth.SessionManager.Session;
import com.example.petlog.feature.auth.ui.AccountSettingsFragment.SignOutModel;
import com.example.petlog.feature.auth.ui.AccountSettingsFragment.SignOutState;
import com.example.petlog.feature.auth.ui.AuthActivity;
import com.example.petlog.feature.care.notifications.CareGoalNotifications;
import com.example.petlog.feature.care.notifications.CareGoalWorker;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.time.Instant;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!BuildConfig.LOCAL_PREVIEW && !PrivacyConsent.isAccepted(this)) {
            startActivity(new Intent(this, AuthActivity.class).setAction(getIntent().getAction()));
            finish();
            return;
        }
        setContentView(R.layout.activity_main);


        NavHostFragment navHostFragment =
                (NavHostFragment) getSupportFragmentManager()
                        .findFragmentById(R.id.nav_host_fragment);

        if (navHostFragment == null) {
            throw new IllegalStateException("NavHostFragment not found");
        }

        NavController navController =
                navHostFragment.getNavController();

        BottomNavigationView bottomNavigation =
                findViewById(R.id.bottomNavigation);

        NavigationUI.setupWithNavController(
                bottomNavigation,
                navController
        );
        View root = findViewById(R.id.mainRoot);
        View navHost = findViewById(R.id.nav_host_fragment);
        View navigationArea = findViewById(R.id.bottomNavigationArea);
        applyMainInsets(root, navHost, navigationArea, bottomNavigation);

        Window window = getWindow();
        WindowInsetsControllerCompat systemBars = WindowCompat.getInsetsController(window, root);
        boolean originalLightNavigation = systemBars.isAppearanceLightNavigationBars();
        boolean originalContrast = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && window.isNavigationBarContrastEnforced();
        int originalNavigationColor = window.getNavigationBarColor();
        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            boolean showNavigation = destination.getId() != R.id.petEditorFragment
                    && destination.getId() != R.id.diaryEditorFragment
                    && destination.getId() != R.id.accountSettingsFragment;
            navigationArea.setVisibility(showNavigation ? View.VISIBLE : View.GONE);
            systemBars.setAppearanceLightNavigationBars(showNavigation || originalLightNavigation);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setNavigationBarContrastEnforced(!showNavigation && originalContrast);
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.setNavigationBarColor(showNavigation ? Color.WHITE : originalNavigationColor);
            }
            ViewCompat.requestApplyInsets(root);
        });
        openCareFromNotification(getIntent());
        new ViewModelProvider(this).get(SignOutModel.class).state().observe(this, state -> {
            if (state == SignOutState.DONE) {
                Intent auth = new Intent(this, AuthActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(auth);
            }
        });
    }

    private void applyMainInsets(View root, View navHost, View navigationArea,
                                 BottomNavigationView navigation) {
        // Reserve room for system controls in the white container while keeping the tab items above them.
        ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> insets);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safeArea = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.displayCutout());
            navigationArea.setPadding(safeArea.left, 0, safeArea.right, safeArea.bottom);

            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets editorBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.ime());
            navHost.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    navigationArea.getVisibility() == View.GONE ? editorBottom.bottom : 0);
            return insets;
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openCareFromNotification(intent);
    }

    private void openCareFromNotification(Intent intent) {
        if (!CareGoalWorker.OPEN_CARE.equals(intent.getAction())) return;
        BottomNavigationView navigation = findViewById(R.id.bottomNavigation);
        navigation.setSelectedItemId(R.id.careFragment);
        intent.setAction(null);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing() || BuildConfig.LOCAL_PREVIEW) {
            return;
        }
        // 백그라운드에서 돌아올 때도 세션을 확인하고, 필요한 갱신은 인증 화면에 맡깁니다.
        Session session = new SessionManager(this).read();
        if (session == null || !session.isValidAt(Instant.now().getEpochSecond())) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        CareGoalNotifications.sync(this);
    }
}
