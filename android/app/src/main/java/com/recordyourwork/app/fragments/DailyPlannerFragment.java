package com.recordyourwork.app.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.recordyourwork.app.R;
import com.recordyourwork.app.activities.ActivityDetailsActivity;
import com.recordyourwork.app.activities.AddEditActivityActivity;
import com.recordyourwork.app.adapters.TimetableAdapter;
import com.recordyourwork.app.database.ActivityEntity;
import com.recordyourwork.app.network.TokenManager;
import com.recordyourwork.app.repository.PlannerRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

public class DailyPlannerFragment extends Fragment {

    private LocalDate selectedDate;
    private TimetableAdapter adapter;
    private TextView tvSelectedDate;
    private PlannerRepository repository;
    private TokenManager tokenManager;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_daily_planner, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tokenManager = new TokenManager(requireContext());
        repository = new PlannerRepository(requireContext());
        selectedDate = LocalDate.now(ZoneId.of(tokenManager.getTimezone()));

        tvSelectedDate = view.findViewById(R.id.tvSelectedDate);
        RecyclerView rv = view.findViewById(R.id.rvTimetable);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new TimetableAdapter(activity -> {
            Intent intent = new Intent(requireContext(), ActivityDetailsActivity.class);
            intent.putExtra("activityUuid", activity.activityUuid);
            startActivity(intent);
        });
        rv.setAdapter(adapter);

        view.findViewById(R.id.btnPrevDay).setOnClickListener(v -> {
            selectedDate = selectedDate.minusDays(1);
            loadDay();
        });
        view.findViewById(R.id.btnNextDay).setOnClickListener(v -> {
            selectedDate = selectedDate.plusDays(1);
            loadDay();
        });
        view.findViewById(R.id.btnToday).setOnClickListener(v -> {
            selectedDate = LocalDate.now(ZoneId.of(tokenManager.getTimezone()));
            loadDay();
        });
        view.findViewById(R.id.btnAddActivity).setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), AddEditActivityActivity.class);
            intent.putExtra("date", selectedDate.toString());
            startActivity(intent);
        });

        loadDay();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (repository != null) {
            loadDay();
        }
    }

    private void loadDay() {
        String iso = selectedDate.toString();
        tvSelectedDate.setText(iso + " (" + selectedDate.getDayOfWeek() + ")");
        ZoneId zone = ZoneId.of(tokenManager.getTimezone());
        LocalDate today = LocalDate.now(zone);
        int currentHour = ZonedDateTime.now(zone).getHour();

        Executors.newSingleThreadExecutor().execute(() -> {
            List<ActivityEntity> activities = repository.loadActivitiesForDate(iso);
            List<TimetableAdapter.HourRow> rows = new ArrayList<>(24);
            for (int h = 0; h < 24; h++) {
                TimetableAdapter.HourRow row = new TimetableAdapter.HourRow();
                row.hour = h;
                row.currentHour = selectedDate.equals(today) && h == currentHour;
                String s = String.format("%02d:00", h);
                String e = h == 23 ? "24:00" : String.format("%02d:00", h + 1);
                for (ActivityEntity act : activities) {
                    if (act.startTime.compareTo(e) < 0 && act.endTime.compareTo(s) > 0) {
                        row.activities.add(act);
                    }
                }
                rows.add(row);
            }
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> adapter.submitData(rows));
            }
        });
    }
}
