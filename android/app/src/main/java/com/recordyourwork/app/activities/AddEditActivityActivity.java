package com.recordyourwork.app.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.recordyourwork.app.R;
import com.recordyourwork.app.database.ActivityEntity;
import com.recordyourwork.app.database.AppDatabase;
import com.recordyourwork.app.network.TokenManager;
import com.recordyourwork.app.repository.PlannerRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.Executors;

public class AddEditActivityActivity extends AppCompatActivity {

    private static final String[] STATUSES = {
            "NOT_STARTED", "IN_PROGRESS", "PARTIALLY_COMPLETED", "COMPLETED", "SKIPPED"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_edit);

        String existingUuid = getIntent().getStringExtra("activityUuid");
        String defaultDate = getIntent().getStringExtra("date");
        if (defaultDate == null || defaultDate.isEmpty()) {
            defaultDate = LocalDate.now(ZoneId.of(new TokenManager(this).getTimezone())).toString();
        }

        EditText etTitle = findViewById(R.id.etTitle);
        EditText etDesc = findViewById(R.id.etDescription);
        EditText etDate = findViewById(R.id.etDate);
        EditText etStart = findViewById(R.id.etStartTime);
        EditText etEnd = findViewById(R.id.etEndTime);
        Spinner spStatus = findViewById(R.id.spStatus);
        EditText etPct = findViewById(R.id.etCompletion);
        EditText etRemarks = findViewById(R.id.etRemarks);
        TextView tvError = findViewById(R.id.tvError);

        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, STATUSES);
        spStatus.setAdapter(spinnerAdapter);

        etDate.setText(defaultDate);
        etStart.setText("09:00");
        etEnd.setText("10:00");
        etPct.setText("0");

        if (existingUuid != null) {
            Executors.newSingleThreadExecutor().execute(() -> {
                ActivityEntity existing = AppDatabase.getInstance(this).activityDao().findByUuid(existingUuid);
                if (existing != null) {
                    runOnUiThread(() -> {
                        etTitle.setText(existing.title);
                        etDesc.setText(existing.description);
                        etDate.setText(existing.activityDate);
                        etStart.setText(existing.startTime);
                        etEnd.setText(existing.endTime);
                        etPct.setText(String.valueOf((int) existing.completionPercentage));
                        etRemarks.setText(existing.remarks);
                        for (int i = 0; i < STATUSES.length; i++) {
                            if (STATUSES[i].equals(existing.status)) {
                                spStatus.setSelection(i);
                                break;
                            }
                        }
                    });
                }
            });
        }

        PlannerRepository repo = new PlannerRepository(this);
        findViewById(R.id.btnSaveActivity).setOnClickListener(v -> {
            tvError.setVisibility(View.GONE);
            String title = etTitle.getText().toString();
            String desc = etDesc.getText().toString();
            String date = etDate.getText().toString().trim();
            String start = etStart.getText().toString().trim();
            String end = etEnd.getText().toString().trim();
            String status = (String) spStatus.getSelectedItem();
            double pct = 0.0;
            try {
                pct = Double.parseDouble(etPct.getText().toString().trim());
            } catch (Exception ignored) {
            }
            String remarks = etRemarks.getText().toString();

            double finalPct = pct;
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    repo.saveActivityOfflineFirst(existingUuid, title, desc, date, start, end, status, finalPct, remarks);
                    runOnUiThread(this::finish);
                } catch (Exception ex) {
                    runOnUiThread(() -> {
                        tvError.setText(ex.getMessage());
                        tvError.setVisibility(View.VISIBLE);
                    });
                }
            });
        });
    }
}
