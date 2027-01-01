package com.recordyourwork.app.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface NoteDao {
    @Query("SELECT * FROM notes WHERE (activityUuid = :activityUuid OR (:activityId IS NOT NULL AND activityId = :activityId)) AND deleted = 0 ORDER BY updatedAt ASC")
    List<NoteEntity> getForActivity(String activityUuid, Long activityId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(NoteEntity entity);
}
