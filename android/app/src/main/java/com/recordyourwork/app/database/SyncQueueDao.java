package com.recordyourwork.app.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue WHERE syncState IN ('PENDING_SYNC', 'SYNC_FAILED') ORDER BY createdAtEpochMs ASC")
    List<SyncQueueEntity> getPendingOperations();

    @Query("SELECT * FROM sync_queue WHERE syncState = 'CONFLICT'")
    List<SyncQueueEntity> getConflicts();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(SyncQueueEntity item);

    @Query("DELETE FROM sync_queue WHERE clientOperationId = :opId")
    void deleteById(String opId);
}
