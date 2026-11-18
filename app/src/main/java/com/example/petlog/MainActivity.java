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

        NavigationUI.setupWithNavController(
                bottomNavigation,
                navController
        );
        View root = findViewById(R.id.mainRoot);
        View navHost = findViewById(R.id.nav_host_fragment);
        applyMainInsets(root, navHost, bottomNavigation);
        navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
            bottomNavigation.setVisibility(destination.getId() == R.id.petEditorFragment
                    || destination.getId() == R.id.diaryEditorFragment
                    ? View.GONE : View.VISIBLE);
            ViewCompat.requestApplyInsets(root);
        });
        openCareFromNotification(getIntent());
    }

    private void applyMainInsets(View root, View navHost, BottomNavigationView navigation) {
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) navigation.getLayoutParams();
        int start = margins.getMarginStart();
        int end = margins.getMarginEnd();
        int bottom = margins.bottomMargin;

        // Apply the system navigation inset to the floating bar's margins instead of its padding.
        ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> insets);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safeArea = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.displayCutout());
            boolean rtl = navigation.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int safeStart = start + (rtl ? safeArea.right : safeArea.left);
            int safeEnd = end + (rtl ? safeArea.left : safeArea.right);
            int safeBottom = bottom + safeArea.bottom;
            if (margins.getMarginStart() != safeStart || margins.getMarginEnd() != safeEnd
                    || margins.bottomMargin != safeBottom) {
                margins.setMarginStart(safeStart);
                margins.setMarginEnd(safeEnd);
                margins.bottomMargin = safeBottom;
                navigation.setLayoutParams(margins);
            }

            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets editorBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
                    | WindowInsetsCompat.Type.ime());
            navHost.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    navigation.getVisibility() == View.GONE ? editorBottom.bottom : 0);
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
