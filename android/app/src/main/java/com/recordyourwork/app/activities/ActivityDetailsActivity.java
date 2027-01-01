package com.recordyourwork.app.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.recordyourwork.app.R;
import com.recordyourwork.app.adapters.NoteAdapter;
import com.recordyourwork.app.database.ActivityEntity;
import com.recordyourwork.app.database.AppDatabase;
import com.recordyourwork.app.database.NoteEntity;
import com.recordyourwork.app.repository.PlannerRepository;
import java.util.List;
import java.util.concurrent.Executors;

public class ActivityDetailsActivity extends AppCompatActivity {

    private String activityUuid;
    private ActivityEntity currentActivity;
    private NoteAdapter noteAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_details);

        activityUuid = getIntent().getStringExtra("activityUuid");
        TextView tvTitle = findViewById(R.id.tvDetailTitle);
        TextView tvMeta = findViewById(R.id.tvDetailMeta);
        EditText etNoteTitle = findViewById(R.id.etNoteTitle);
        EditText etNoteContent = findViewById(R.id.etNoteContent);
        RecyclerView rvNotes = findViewById(R.id.rvNotes);

        rvNotes.setLayoutManager(new LinearLayoutManager(this));
        noteAdapter = new NoteAdapter();
        rvNotes.setAdapter(noteAdapter);

        PlannerRepository repo = new PlannerRepository(this);
        AppDatabase db = AppDatabase.getInstance(this);

        Runnable reload = () -> Executors.newSingleThreadExecutor().execute(() -> {
            currentActivity = db.activityDao().findByUuid(activityUuid);
            if (currentActivity == null) return;
            List<NoteEntity> notes = db.noteDao().getForActivity(activityUuid, currentActivity.activityId);
            runOnUiThread(() -> {
                tvTitle.setText(currentActivity.title);
                tvMeta.setText(currentActivity.activityDate + " · " + currentActivity.startTime + "-" + currentActivity.endTime
                        + " · " + currentActivity.status + " (" + (int) currentActivity.completionPercentage + "%)");
                noteAdapter.submitNotes(notes);
            });
        });

        reload.run();

        findViewById(R.id.btnMarkCompleted).setOnClickListener(v -> Executors.newSingleThreadExecutor().execute(() -> {
            if (currentActivity == null) return;
            repo.saveActivityOfflineFirst(
                    currentActivity.activityUuid,
                    currentActivity.title,
                    currentActivity.description,
                    currentActivity.activityDate,
                    currentActivity.startTime,
                    currentActivity.endTime,
                    "COMPLETED",
                    100.0,
                    currentActivity.remarks
            );
            reload.run();
        }));

        findViewById(R.id.btnEditActivity).setOnClickListener(v -> {
            Intent intent = new Intent(this, AddEditActivityActivity.class);
            intent.putExtra("activityUuid", activityUuid);
            startActivity(intent);
        });

        findViewById(R.id.btnAddNote).setOnClickListener(v -> {
            String content = etNoteContent.getText().toString().trim();
            if (content.isEmpty() || currentActivity == null) return;
            String title = etNoteTitle.getText().toString().trim();
            Executors.newSingleThreadExecutor().execute(() -> {
                repo.addNoteOfflineFirst(currentActivity.activityId, currentActivity.activityUuid, title, content);
                runOnUiThread(() -> {
                    etNoteTitle.setText("");
                    etNoteContent.setText("");
                });
                reload.run();
            });
        });
    }
}
