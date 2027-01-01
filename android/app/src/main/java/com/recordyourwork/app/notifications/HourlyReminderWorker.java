package com.recordyourwork.app.notifications;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.recordyourwork.app.R;
import com.recordyourwork.app.models.Phase4To10Dtos;
import com.recordyourwork.app.network.ApiClient;
import com.recordyourwork.app.network.InsightsAndNotificationsApi;
import com.recordyourwork.app.network.TokenManager;
import java.util.List;
import java.util.concurrent.TimeUnit;
import retrofit2.Response;

public class HourlyReminderWorker extends Worker {

    private static final String CHANNEL_ID = "ryw_hourly_reminders";
    private static final String WORK_NAME = "ryw_hourly_reminder_work";

    public HourlyReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        TokenManager tm = new TokenManager(ctx);
        if (tm.getAccessToken() == null || tm.getAccessToken().isEmpty()) {
            return Result.success();
        }
        try {
            InsightsAndNotificationsApi api = ApiClient.buildRetrofit(ctx, tm)
                    .create(InsightsAndNotificationsApi.class);
            Response<List<Phase4To10Dtos.NotificationDto>> res = api.evaluateHourly().execute();
            if (res.isSuccessful() && res.body() != null) {
                for (Phase4To10Dtos.NotificationDto n : res.body()) {
                    postSystemNotification(ctx, n);
                    if (n.notificationId != null) {
                        api.markDelivered(n.notificationId).execute();
                    }
                }
            }
            return Result.success();
        } catch (Exception ex) {
            return Result.retry();
        }
    }

    private void postSystemNotification(Context ctx, Phase4To10Dtos.NotificationDto dto) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Hourly Activity Reminders", NotificationManager.IMPORTANCE_DEFAULT);
        nm.createNotificationChannel(channel);

        int notifId = dto.notificationId != null ? dto.notificationId.intValue() : (int) System.currentTimeMillis();
        Notification notification = new Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(dto.title != null ? dto.title : "RecordYourWork Hourly Review")
                .setContentText(dto.message != null ? dto.message : "Review the past hour and update progress.")
                .setAutoCancel(true)
                .build();
        nm.notify(notifId, notification);
    }

    public static void schedulePeriodic(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(
                HourlyReminderWorker.class, 1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req);
    }
}
