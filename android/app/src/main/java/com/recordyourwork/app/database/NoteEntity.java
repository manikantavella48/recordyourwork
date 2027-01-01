package com.recordyourwork.app.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "notes")
public class NoteEntity {
    @PrimaryKey
    @NonNull
    public String noteUuid;

    public Long noteId;
    public Long activityId;
    public String activityUuid;
    public String noteTitle;
    public String noteContent;
    public long version;
    public String syncState;
    public String updatedAt;
    public boolean deleted;
}
