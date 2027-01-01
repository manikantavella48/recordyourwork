-- Phases 4-10: Notifications refinements, Devices, Goals, Habits, Habit Logs
-- Split DDL statements for MySQL 8 and TiDB Cloud compatibility.
ALTER TABLE notifications ADD COLUMN title VARCHAR(200) NULL AFTER notification_type;
ALTER TABLE notifications ADD COLUMN message TEXT NULL AFTER title;
ALTER TABLE notifications ADD COLUMN scheduled_hour INT NULL AFTER message;
ALTER TABLE notifications ADD COLUMN opened_at DATETIME(3) NULL AFTER delivered_at;
ALTER TABLE notifications ADD COLUMN action_taken VARCHAR(50) NULL AFTER delivery_status;
ALTER TABLE notifications ADD INDEX idx_notification_user_scheduled (user_id, scheduled_at);

CREATE TABLE IF NOT EXISTS devices (
    device_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    platform VARCHAR(30) NOT NULL,
    device_identifier VARCHAR(180) NOT NULL,
    push_token VARCHAR(512) NULL,
    last_seen_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_user_device_identifier (user_id, device_identifier),
    CONSTRAINT fk_device_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS goals (
    goal_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    goal_uuid VARCHAR(36) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    target_value DECIMAL(10,2) NOT NULL DEFAULT 1.00,
    current_value DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    unit VARCHAR(40) NOT NULL DEFAULT 'hours',
    period VARCHAR(30) NOT NULL DEFAULT 'MONTHLY',
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    deleted_at DATETIME(3) NULL,
    INDEX idx_goal_user_status (user_id, status),
    CONSTRAINT fk_goal_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS habits (
    habit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    habit_uuid VARCHAR(36) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    recurrence_rule VARCHAR(40) NOT NULL DEFAULT 'DAILY',
    target_count INT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    deleted_at DATETIME(3) NULL,
    INDEX idx_habit_user_active (user_id, is_active),
    CONSTRAINT fk_habit_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS habit_logs (
    habit_log_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    habit_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    log_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DONE',
    note TEXT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_habit_log_date (habit_id, log_date),
    INDEX idx_habit_log_user_date (user_id, log_date),
    CONSTRAINT fk_habit_log_habit FOREIGN KEY (habit_id) REFERENCES habits(habit_id) ON DELETE CASCADE,
    CONSTRAINT fk_habit_log_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);
