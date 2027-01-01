package com.recordyourwork.app.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "activities")
public class ActivityEntity {
    @PrimaryKey
    @NonNull
    public String activityUuid;

    public Long activityId;
    public Long userId;
    public Long categoryId;
    public String categoryName;
    public String title;
    public String description;
    public String activityDate;
    public String startTime;
    public String endTime;
    public String priority;
    public String status;
    public double completionPercentage;
    public String remarks;
    public long version;
    public String syncState; // LOCAL_ONLY, PENDING_SYNC, SYNCED, CONFLICT, SYNC_FAILED
    public String updatedAt;
    public boolean deleted;
}
