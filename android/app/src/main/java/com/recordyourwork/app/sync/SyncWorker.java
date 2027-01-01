package com.recordyourwork.app.sync;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.recordyourwork.app.repository.PlannerRepository;

public class SyncWorker extends Worker {

    private static final String UNIQUE_SYNC_WORK = "ryw_sync_work";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            new PlannerRepository(getApplicationContext()).flushSyncQueue();
            return Result.success();
        } catch (Exception ex) {
            return Result.retry();
        }
    }

    public static void enqueueOneTime(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(UNIQUE_SYNC_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req);
    }
}
