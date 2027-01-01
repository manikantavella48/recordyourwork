package com.recordyourwork.app.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "sync_queue")
public class SyncQueueEntity {
    @PrimaryKey
    @NonNull
    public String clientOperationId;

    public String entityType; // ACTIVITY | NOTE
    public String operation;  // CREATE | UPDATE | DELETE
    public String recordUuid;
    public Long baseVersion;
    public Long activityId;
    public String activityUuid;
    public String payloadJson;
    public String syncState;  // PENDING_SYNC | CONFLICT | SYNC_FAILED
    public int retryCount;
    public String lastError;
    public long createdAtEpochMs;
}
