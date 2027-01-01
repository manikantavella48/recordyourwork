package com.recordyourwork.sync.repository;

import com.recordyourwork.sync.entity.SyncLog;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SyncLogRepository extends JpaRepository<SyncLog, Long> {
    Optional<SyncLog> findByUserIdAndClientOperationId(Long userId, String clientOperationId);
}
