package com.example.petlog;

import android.content.Intent;
import android.os.Bundle;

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
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.time.Instant;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.nav_host_fragment), (v, insets) -> {
                    Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());

                    v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
                    return insets;
                }
        );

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
