package com.recordyourwork.app.activities;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.recordyourwork.app.R;
import com.recordyourwork.app.fragments.DailyPlannerFragment;
import com.recordyourwork.app.fragments.DashboardFragment;
import com.recordyourwork.app.fragments.InsightsFragment;
import com.recordyourwork.app.fragments.SettingsFragment;
import com.recordyourwork.app.notifications.HourlyReminderWorker;
import com.recordyourwork.app.notifications.NotificationPermissionHelper;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        NotificationPermissionHelper.requestIfNeeded(this);
        HourlyReminderWorker.schedulePeriodic(this);

        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setOnItemSelectedListener(item -> {
            Fragment target;
            int id = item.getItemId();
            if (id == R.id.menu_planner) {
                target = new DailyPlannerFragment();
            } else if (id == R.id.menu_insights) {
                target = new InsightsFragment();
            } else if (id == R.id.menu_settings) {
                target = new SettingsFragment();
            } else {
                target = new DashboardFragment();
            }
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainer, target)
                    .commit();
            return true;
        });

        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.menu_dashboard);
        }
    }
}
