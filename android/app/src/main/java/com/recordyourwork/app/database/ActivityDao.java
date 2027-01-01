package com.recordyourwork.app.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface ActivityDao {
    @Query("SELECT * FROM activities WHERE activityDate = :date AND deleted = 0 ORDER BY startTime ASC")
    List<ActivityEntity> getByDate(String date);

    @Query("SELECT * FROM activities WHERE activityUuid = :uuid LIMIT 1")
    ActivityEntity findByUuid(String uuid);

    @Query("SELECT * FROM activities WHERE activityId = :id LIMIT 1")
    ActivityEntity findByServerId(long id);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ActivityEntity entity);
}
