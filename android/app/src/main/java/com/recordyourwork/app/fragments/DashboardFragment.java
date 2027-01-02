package com.recordyourwork.app.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.recordyourwork.app.R;
import com.recordyourwork.app.activities.AddEditActivityActivity;
import com.recordyourwork.app.database.ActivityEntity;
import com.recordyourwork.app.network.TokenManager;
import com.recordyourwork.app.repository.PlannerRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Executors;

public class DashboardFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_dashboard, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TokenManager tm = new TokenManager(requireContext());
        PlannerRepository repo = new PlannerRepository(requireContext());

        TextView tvWelcome = view.findViewById(R.id.tvWelcome);
        TextView tvClock = view.findViewById(R.id.tvLiveClock);
        TextView tvSummary = view.findViewById(R.id.tvSummary);

        String role = tm.getRole();
        String dept = tm.getDepartmentLabel();
        String contextLine = (dept != null && !dept.isEmpty())
                ? " [" + role + " · " + dept + "]"
                : " [" + role + "]";
        tvWelcome.setText("Welcome back, " + tm.getUserName() + contextLine);
        ZoneId zone = ZoneId.of(tm.getTimezone());
        tvClock.setText(ZonedDateTime.now(zone).format(DateTimeFormatter.ofPattern("EEE dd MMM yyyy HH:mm")) + " (" + zone.getId() + ")");

        view.findViewById(R.id.btnQuickAdd).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AddEditActivityActivity.class)));

        view.findViewById(R.id.btnSyncNow).setOnClickListener(v ->
                Executors.newSingleThreadExecutor().execute(() -> {
                    try {
                        repo.flushSyncQueue();
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() ->
                                    Toast.makeText(requireContext(), "Sync completed", Toast.LENGTH_SHORT).show());
                        }
                    } catch (Exception ex) {
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() ->
                                    Toast.makeText(requireContext(), "Offline or sync failed: " + ex.getMessage(), Toast.LENGTH_SHORT).show());
                        }
                    }
                }));

        String today = LocalDate.now(zone).toString();
        Executors.newSingleThreadExecutor().execute(() -> {
            List<ActivityEntity> list = repo.loadActivitiesForDate(today);
            long completed = list.stream().filter(a -> "COMPLETED".equals(a.status)).count();
            if (getActivity() != null) {
                getActivity().runOnUiThread(() ->
                        tvSummary.setText("Today (" + today + "): " + list.size() + " activities · " + completed + " completed"));
            }
        });
    }
}
