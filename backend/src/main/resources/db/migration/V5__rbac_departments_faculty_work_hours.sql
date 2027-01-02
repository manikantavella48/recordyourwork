-- Phase 11 (College ERP Upgrade): RBAC Roles/Permissions, Departments, HOD & Faculty History, Historical Activity Department Snapshot
-- Discrete single-clause DDL statements for full MySQL 8 and TiDB Cloud compatibility.

CREATE TABLE IF NOT EXISTS departments (
    department_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    department_code VARCHAR(40) NOT NULL UNIQUE,
    department_name VARCHAR(150) NOT NULL,
    description TEXT NULL,
    hod_user_id BIGINT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    deleted_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_department_status (status),
    INDEX idx_department_hod (hod_user_id)
);

ALTER TABLE users ADD COLUMN employee_id VARCHAR(60) NULL AFTER user_id;
ALTER TABLE users ADD COLUMN mobile_number VARCHAR(30) NULL AFTER email;
ALTER TABLE users ADD COLUMN department_id BIGINT NULL AFTER role;
ALTER TABLE users ADD COLUMN designation VARCHAR(120) NULL AFTER department_id;
ALTER TABLE users ADD COLUMN date_of_joining DATE NULL AFTER designation;
ALTER TABLE users ADD COLUMN deleted_at DATETIME(3) NULL AFTER updated_at;
ALTER TABLE users MODIFY COLUMN role VARCHAR(30) NOT NULL DEFAULT 'FACULTY';
ALTER TABLE users ADD UNIQUE KEY uq_user_employee_id (employee_id);
ALTER TABLE users ADD INDEX idx_user_role_dept (role, department_id);
ALTER TABLE users ADD CONSTRAINT fk_user_department FOREIGN KEY (department_id) REFERENCES departments(department_id) ON DELETE SET NULL;

UPDATE users SET role = 'FACULTY' WHERE role = 'USER';

ALTER TABLE departments ADD CONSTRAINT fk_department_hod_user FOREIGN KEY (hod_user_id) REFERENCES users(user_id) ON DELETE SET NULL;

ALTER TABLE activities ADD COLUMN department_id BIGINT NULL AFTER user_id;
ALTER TABLE activities ADD INDEX idx_activity_dept_date (department_id, activity_date);
ALTER TABLE activities ADD CONSTRAINT fk_activity_department FOREIGN KEY (department_id) REFERENCES departments(department_id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS department_hod_history (
    history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    department_id BIGINT NOT NULL,
    hod_user_id BIGINT NOT NULL,
    assigned_by BIGINT NULL,
    assigned_from DATETIME(3) NOT NULL,
    assigned_to DATETIME(3) NULL,
    remarks VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_hod_hist_dept (department_id, assigned_from),
    INDEX idx_hod_hist_user (hod_user_id, assigned_from),
    CONSTRAINT fk_hod_hist_dept FOREIGN KEY (department_id) REFERENCES departments(department_id) ON DELETE CASCADE,
    CONSTRAINT fk_hod_hist_user FOREIGN KEY (hod_user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS faculty_department_history (
    history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL,
    assigned_by BIGINT NULL,
    assigned_from DATETIME(3) NOT NULL,
    assigned_to DATETIME(3) NULL,
    transfer_reason VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_fac_hist_user (user_id, assigned_from),
    INDEX idx_fac_hist_dept (department_id, assigned_from),
    CONSTRAINT fk_fac_hist_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_fac_hist_dept FOREIGN KEY (department_id) REFERENCES departments(department_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS roles (
    role_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_name VARCHAR(30) NOT NULL UNIQUE,
    description VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);

CREATE TABLE IF NOT EXISTS permissions (
    permission_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    permission_key VARCHAR(80) NOT NULL UNIQUE,
    description VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);

CREATE TABLE IF NOT EXISTS role_permissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    UNIQUE KEY uq_role_permission (role_id, permission_id),
    CONSTRAINT fk_rp_role FOREIGN KEY (role_id) REFERENCES roles(role_id) ON DELETE CASCADE,
    CONSTRAINT fk_rp_permission FOREIGN KEY (permission_id) REFERENCES permissions(permission_id) ON DELETE CASCADE
);
