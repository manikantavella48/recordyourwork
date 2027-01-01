-- Phase 3: Hourly Timetable, Activity UUIDs/Optimistic Locking, Notes & Sync
-- Discrete single-clause ALTER TABLE statements ensure full compatibility with both MySQL 8 and TiDB Cloud.
ALTER TABLE activities ADD COLUMN activity_uuid VARCHAR(36) NULL AFTER activity_id;
ALTER TABLE activities ADD COLUMN activity_date DATE NULL AFTER description;
ALTER TABLE activities ADD COLUMN start_time TIME NULL AFTER activity_date;
ALTER TABLE activities ADD COLUMN end_time TIME NULL AFTER start_time;
ALTER TABLE activities ADD COLUMN actual_start DATETIME(3) NULL AFTER end_datetime;
ALTER TABLE activities ADD COLUMN actual_end DATETIME(3) NULL AFTER actual_start;
ALTER TABLE activities ADD COLUMN completed_at DATETIME(3) NULL AFTER actual_duration_minutes;
ALTER TABLE activities ADD COLUMN version BIGINT NOT NULL DEFAULT 0 AFTER remarks;
ALTER TABLE activities ADD COLUMN updated_by BIGINT NULL AFTER deleted_at;

UPDATE activities
SET activity_uuid = UUID()
WHERE activity_uuid IS NULL;

UPDATE activities
SET activity_date = DATE(start_datetime),
    start_time = TIME(start_datetime),
    end_time = TIME(end_datetime)
WHERE activity_date IS NULL;

-- Migrate earlier PENDING status values to NOT_STARTED before applying NOT_STARTED default
UPDATE activities
SET status = 'NOT_STARTED'
WHERE status = 'PENDING';

ALTER TABLE activities MODIFY COLUMN activity_uuid VARCHAR(36) NOT NULL;
ALTER TABLE activities MODIFY COLUMN activity_date DATE NOT NULL;
ALTER TABLE activities MODIFY COLUMN start_time TIME NOT NULL;
ALTER TABLE activities MODIFY COLUMN end_time TIME NOT NULL;
ALTER TABLE activities MODIFY COLUMN status VARCHAR(30) NOT NULL DEFAULT 'NOT_STARTED';
ALTER TABLE activities ADD UNIQUE KEY uq_activity_uuid (activity_uuid);
ALTER TABLE activities ADD INDEX idx_activity_user_date (user_id, activity_date);
ALTER TABLE activities ADD INDEX idx_activity_user_status (user_id, status);

ALTER TABLE notes ADD COLUMN note_uuid VARCHAR(36) NULL AFTER note_id;
ALTER TABLE notes ADD COLUMN version BIGINT NOT NULL DEFAULT 0 AFTER note_content;
ALTER TABLE notes ADD COLUMN deleted_at DATETIME(3) NULL AFTER updated_at;

UPDATE notes
SET note_uuid = UUID()
WHERE note_uuid IS NULL;

ALTER TABLE notes MODIFY COLUMN note_uuid VARCHAR(36) NOT NULL;
ALTER TABLE notes ADD UNIQUE KEY uq_note_uuid (note_uuid);
ALTER TABLE notes ADD INDEX idx_note_activity_created (activity_id, created_at);
ALTER TABLE notes ADD INDEX idx_note_user_activity (user_id, activity_id);

CREATE TABLE IF NOT EXISTS sync_logs (
    sync_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    client_operation_id VARCHAR(100) NOT NULL,
    record_uuid VARCHAR(36) NOT NULL,
    entity_type VARCHAR(40) NOT NULL,
    operation VARCHAR(20) NOT NULL,
    sync_status VARCHAR(30) NOT NULL,
    server_version BIGINT NULL,
    response_payload TEXT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_sync_user_op (user_id, client_operation_id),
    INDEX idx_sync_user_record (user_id, record_uuid),
    CONSTRAINT fk_sync_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);
