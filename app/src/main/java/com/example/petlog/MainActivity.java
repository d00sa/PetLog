package com.example.petlog;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.core.auth.SessionManager.Session;
import com.example.petlog.feature.auth.ui.AuthActivity;
import com.example.petlog.feature.care.notifications.CareGoalWorker;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.time.Instant;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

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
        applyBottomNavigationInsets(bottomNavigation);

        NavigationUI.setupWithNavController(
                bottomNavigation,
                navController
        );
        View navHost = findViewById(R.id.nav_host_fragment);
        ViewCompat.setOnApplyWindowInsetsListener(navHost, (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets editorBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.ime());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    bottomNavigation.getVisibility() == View.GONE ? editorBottom.bottom : 0);
            return insets;
        });
        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            bottomNavigation.setVisibility(destination.getId() == R.id.petEditorFragment
                    ? View.GONE : View.VISIBLE);
            ViewCompat.requestApplyInsets(navHost);
        });
        openCareFromNotification(getIntent());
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

    private void applyBottomNavigationInsets(BottomNavigationView navigation) {
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) navigation.getLayoutParams();
        int start = margins.getMarginStart();
        int end = margins.getMarginEnd();
        int bottom = margins.bottomMargin;

        // Replace Material's inset padding so the floating bar stays above the system controls.
        ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> {
            Insets safeArea = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.displayCutout());
            boolean rtl = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            margins.setMarginStart(start + (rtl ? safeArea.right : safeArea.left));
            margins.setMarginEnd(end + (rtl ? safeArea.left : safeArea.right));
            margins.bottomMargin = bottom + safeArea.bottom;
            view.setLayoutParams(margins);
            return insets;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (BuildConfig.LOCAL_PREVIEW) {
            return;
        }
        // 백그라운드에서 돌아올 때도 세션을 확인하고, 필요한 갱신은 인증 화면에 맡깁니다.
        Session session = new SessionManager(this).read();
        if (session == null || !session.isValidAt(Instant.now().getEpochSecond())) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
        }
    }
}
