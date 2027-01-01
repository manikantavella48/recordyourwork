package com.recordyourwork.app.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.recordyourwork.app.R;
import com.recordyourwork.app.models.Phase4To10Dtos;
import com.recordyourwork.app.network.ApiClient;
import com.recordyourwork.app.network.InsightsAndNotificationsApi;
import com.recordyourwork.app.network.TokenManager;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Executors;
import retrofit2.Response;

public class InsightsFragment extends Fragment {

    private static final String[] PERIODS = {
            "DAILY", "WEEKLY", "MONTHLY", "QUARTERLY", "HALF_YEARLY", "YEARLY"
    };

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_insights, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TokenManager tm = new TokenManager(requireContext());
        InsightsAndNotificationsApi api = ApiClient.buildRetrofit(requireContext(), tm)
                .create(InsightsAndNotificationsApi.class);
        String today = LocalDate.now(ZoneId.of(tm.getTimezone())).toString();

        Spinner sp = view.findViewById(R.id.spReportPeriod);
        TextView tvReport = view.findViewById(R.id.tvReportCard);
        TextView tvGoals = view.findViewById(R.id.tvGoalsSummary);
        TextView tvHabits = view.findViewById(R.id.tvHabitsSummary);

        sp.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, PERIODS));
        sp.setSelection(2); // MONTHLY default

        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                String period = PERIODS[position];
                Executors.newSingleThreadExecutor().execute(() -> {
                    try {
                        Response<Phase4To10Dtos.ProductivityReportResponse> repRes = api.getReport(period, today).execute();
                        Response<List<Phase4To10Dtos.GoalResponse>> goalsRes = api.listGoals().execute();
                        Response<List<Phase4To10Dtos.HabitResponse>> habitsRes = api.listHabits().execute();

                        if (getActivity() == null) return;
                        getActivity().runOnUiThread(() -> {
                            if (repRes.isSuccessful() && repRes.body() != null) {
                                Phase4To10Dtos.ProductivityReportResponse r = repRes.body();
                                tvReport.setText(r.periodLabel + "\nActivities: " + r.totalActivities
                                        + " (" + r.completedCount + " done)\nPlanned: " + r.plannedHours
                                        + "h | Productive: " + r.actualProductiveHours
                                        + "h | Rate: " + r.overallCompletionPercentage + "%");
                            }
                            if (goalsRes.isSuccessful() && goalsRes.body() != null) {
                                StringBuilder gs = new StringBuilder();
                                for (Phase4To10Dtos.GoalResponse g : goalsRes.body()) {
                                    gs.append("• ").append(g.title).append(" (")
                                            .append((int) g.progressPercentage).append("% · ").append(g.status).append(")\n");
                                }
                                tvGoals.setText(gs.length() == 0 ? "No goals yet" : gs.toString());
                            }
                            if (habitsRes.isSuccessful() && habitsRes.body() != null) {
                                StringBuilder hs = new StringBuilder();
                                for (Phase4To10Dtos.HabitResponse h : habitsRes.body()) {
                                    hs.append("• ").append(h.title).append(" (Streak: ")
                                            .append(h.currentStreakDays).append("d)\n");
                                }
                                tvHabits.setText(hs.length() == 0 ? "No habits yet" : hs.toString());
                            }
                        });
                    } catch (Exception ignored) {
                    }
                });
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }
}
