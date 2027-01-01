package com.recordyourwork.app.repository;

import android.content.Context;
import com.google.gson.Gson;
import com.recordyourwork.app.database.ActivityEntity;
import com.recordyourwork.app.database.AppDatabase;
import com.recordyourwork.app.database.NoteEntity;
import com.recordyourwork.app.database.SyncQueueEntity;
import com.recordyourwork.app.models.ActivityDtos;
import com.recordyourwork.app.models.SyncDtos;
import com.recordyourwork.app.network.ApiClient;
import com.recordyourwork.app.network.PlannerApi;
import com.recordyourwork.app.network.SyncApi;
import com.recordyourwork.app.network.TokenManager;
import com.recordyourwork.app.sync.SyncWorker;
import com.recordyourwork.app.validation.ActivityRules;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import retrofit2.Response;
import retrofit2.Retrofit;

public class PlannerRepository {

    private final Context context;
    private final AppDatabase db;
    private final TokenManager tokenManager;
    private final Gson gson = new Gson();

    public PlannerRepository(Context context) {
        this.context = context.getApplicationContext();
        this.db = AppDatabase.getInstance(this.context);
        this.tokenManager = new TokenManager(this.context);
    }

    public List<ActivityEntity> loadActivitiesForDate(String isoDate) {
        try {
            Retrofit retrofit = ApiClient.buildRetrofit(context, tokenManager);
            PlannerApi api = retrofit.create(PlannerApi.class);
            Response<ActivityDtos.DailyPlanResponse> res = api.getPlanForDate(isoDate).execute();
            if (res.isSuccessful() && res.body() != null && res.body().activities != null) {
                for (ActivityDtos.ActivityResponse dto : res.body().activities) {
                    db.activityDao().upsert(fromDto(dto));
                }
            }
        } catch (Exception ignored) {
            // Fall back to Room local cache when offline
        }
        return db.activityDao().getByDate(isoDate);
    }

    public ActivityEntity saveActivityOfflineFirst(
            String existingUuid,
            String title,
            String description,
            String date,
            String startTime,
            String endTime,
            String status,
            double completionPercentage,
            String remarks
    ) {
        String error = ActivityRules.validate(title, date, startTime, endTime, status, completionPercentage);
        if (error != null) {
            throw new IllegalArgumentException(error);
        }

        List<ActivityEntity> sameDay = db.activityDao().getByDate(date);
        for (ActivityEntity other : sameDay) {
            if (existingUuid != null && existingUuid.equals(other.activityUuid)) {
                continue;
            }
            if (ActivityRules.overlaps(startTime, endTime, other.startTime, other.endTime)) {
                throw new IllegalStateException("Overlaps with " + other.title);
            }
        }

        boolean isEdit = existingUuid != null && !existingUuid.isEmpty();
        ActivityEntity existing = isEdit ? db.activityDao().findByUuid(existingUuid) : null;
        String uuid = isEdit ? existingUuid : UUID.randomUUID().toString();

        ActivityEntity entity = existing != null ? existing : new ActivityEntity();
        entity.activityUuid = uuid;
        entity.title = title.trim();
        entity.description = description;
        entity.activityDate = date;
        entity.startTime = startTime;
        entity.endTime = endTime;
        entity.priority = entity.priority != null ? entity.priority : "MEDIUM";
        entity.status = status;
        entity.completionPercentage = "COMPLETED".equals(status) ? 100.0 : completionPercentage;
        entity.remarks = remarks;
        entity.syncState = "PENDING_SYNC";
        entity.deleted = false;
        db.activityDao().upsert(entity);

        ActivityDtos.ActivityRequest req = new ActivityDtos.ActivityRequest();
        req.activityUuid = uuid;
        req.title = entity.title;
        req.description = entity.description;
        req.activityDate = entity.activityDate;
        req.startTime = entity.startTime;
        req.endTime = entity.endTime;
        req.priority = entity.priority;
        req.status = entity.status;
        req.completionPercentage = entity.completionPercentage;
        req.remarks = entity.remarks;
        req.version = isEdit ? entity.version : null;

        SyncQueueEntity op = new SyncQueueEntity();
        op.clientOperationId = UUID.randomUUID().toString();
        op.entityType = "ACTIVITY";
        op.operation = isEdit ? "UPDATE" : "CREATE";
        op.recordUuid = uuid;
        op.baseVersion = isEdit ? entity.version : null;
        op.payloadJson = gson.toJson(req);
        op.syncState = "PENDING_SYNC";
        op.createdAtEpochMs = System.currentTimeMillis();
        db.syncQueueDao().upsert(op);

        SyncWorker.enqueueOneTime(context);
        return entity;
    }

    public NoteEntity addNoteOfflineFirst(Long activityId, String activityUuid, String noteTitle, String noteContent) {
        String noteUuid = UUID.randomUUID().toString();
        NoteEntity entity = new NoteEntity();
        entity.noteUuid = noteUuid;
        entity.activityId = activityId;
        entity.activityUuid = activityUuid;
        entity.noteTitle = noteTitle;
        entity.noteContent = noteContent;
        entity.syncState = "PENDING_SYNC";
        entity.updatedAt = java.time.Instant.now().toString();
        db.noteDao().upsert(entity);

        ActivityDtos.NoteRequest req = new ActivityDtos.NoteRequest();
        req.noteUuid = noteUuid;
        req.noteTitle = noteTitle;
        req.noteContent = noteContent;

        SyncQueueEntity op = new SyncQueueEntity();
        op.clientOperationId = UUID.randomUUID().toString();
        op.entityType = "NOTE";
        op.operation = "CREATE";
        op.recordUuid = noteUuid;
        op.activityId = activityId;
        op.activityUuid = activityUuid;
        op.payloadJson = gson.toJson(req);
        op.syncState = "PENDING_SYNC";
        op.createdAtEpochMs = System.currentTimeMillis();
        db.syncQueueDao().upsert(op);

        SyncWorker.enqueueOneTime(context);
        return entity;
    }

    public void flushSyncQueue() throws Exception {
        List<SyncQueueEntity> pending = db.syncQueueDao().getPendingOperations();
        if (pending.isEmpty()) return;

        List<SyncDtos.SyncOperationDto> ops = new ArrayList<>();
        for (SyncQueueEntity q : pending) {
            SyncDtos.SyncOperationDto dto = new SyncDtos.SyncOperationDto();
            dto.clientOperationId = q.clientOperationId;
            dto.entityType = q.entityType;
            dto.operation = q.operation;
            dto.recordUuid = q.recordUuid;
            dto.baseVersion = q.baseVersion;
            dto.activityId = q.activityId;
            dto.activityUuid = q.activityUuid;
            if ("ACTIVITY".equals(q.entityType) && q.payloadJson != null) {
                dto.activity = gson.fromJson(q.payloadJson, ActivityDtos.ActivityRequest.class);
            } else if ("NOTE".equals(q.entityType) && q.payloadJson != null) {
                dto.note = gson.fromJson(q.payloadJson, ActivityDtos.NoteRequest.class);
            }
            ops.add(dto);
        }

        Retrofit retrofit = ApiClient.buildRetrofit(context, tokenManager);
        SyncApi syncApi = retrofit.create(SyncApi.class);
        Response<SyncDtos.SyncPushResponse> response = syncApi.push(new SyncDtos.SyncPushRequest(ops)).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IllegalStateException("Sync push failed with HTTP " + response.code());
        }

        for (SyncDtos.SyncOperationResultDto res : response.body().results) {
            if ("SYNCED".equals(res.syncStatus)) {
                db.syncQueueDao().deleteById(res.clientOperationId);
                if ("ACTIVITY".equals(res.entityType) && res.serverVersion != null) {
                    ActivityEntity act = db.activityDao().findByUuid(res.recordUuid);
                    if (act != null) {
                        act.version = res.serverVersion;
                        act.syncState = "SYNCED";
                        db.activityDao().upsert(act);
                    }
                }
            } else if ("CONFLICT".equals(res.syncStatus)) {
                for (SyncQueueEntity q : pending) {
                    if (q.clientOperationId.equals(res.clientOperationId)) {
                        q.syncState = "CONFLICT";
                        q.lastError = res.message;
                        db.syncQueueDao().upsert(q);
                    }
                }
            }
        }
    }

    private ActivityEntity fromDto(ActivityDtos.ActivityResponse dto) {
        ActivityEntity e = new ActivityEntity();
        e.activityUuid = dto.activityUuid;
        e.activityId = dto.activityId;
        e.userId = dto.userId;
        e.categoryId = dto.categoryId;
        e.categoryName = dto.categoryName;
        e.title = dto.title;
        e.description = dto.description;
        e.activityDate = dto.activityDate;
        e.startTime = dto.startTime != null && dto.startTime.length() >= 5 ? dto.startTime.substring(0, 5) : dto.startTime;
        e.endTime = dto.endTime != null && dto.endTime.length() >= 5 ? dto.endTime.substring(0, 5) : dto.endTime;
        e.priority = dto.priority;
        e.status = dto.status;
        e.completionPercentage = dto.completionPercentage != null ? dto.completionPercentage : 0.0;
        e.remarks = dto.remarks;
        e.version = dto.version != null ? dto.version : 0L;
        e.syncState = "SYNCED";
        e.updatedAt = dto.updatedAt;
        e.deleted = dto.deletedAt != null;
        return e;
    }
}
