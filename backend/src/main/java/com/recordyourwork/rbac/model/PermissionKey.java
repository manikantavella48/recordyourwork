package com.recordyourwork.rbac.model;

public enum PermissionKey {
    DEPARTMENT_VIEW_ALL("View all departments"),
    DEPARTMENT_VIEW_OWN("View assigned department"),
    DEPARTMENT_MANAGE("Create, edit, and archive/delete departments"),
    DEPARTMENT_ASSIGN_HOD("Assign or change department HOD"),

    USER_VIEW_ALL("View Principal, HOD, and Faculty accounts"),
    USER_VIEW_DEPARTMENT("View faculty accounts in own department"),
    USER_MANAGE_PRINCIPAL("Create, edit, and manage Principal accounts"),
    USER_MANAGE_HOD("Create, edit, and delete HOD accounts"),
    USER_MANAGE_FACULTY("Create, edit, and delete Faculty accounts across institution"),
    USER_MANAGE_DEPARTMENT_FACULTY("Create, edit, and delete Faculty accounts in own department"),
    USER_TRANSFER_DEPARTMENT("Transfer faculty between departments"),
    USER_STATUS_MANAGE("Activate, deactivate, or reset user accounts"),

    REPORT_INSTITUTION("View institution-wide work-hour reports"),
    REPORT_DEPARTMENT("View department work-hour reports"),
    REPORT_FACULTY("View faculty work-hour reports within allowed scope"),
    REPORT_PERSONAL("View personal work-hour reports"),
    REPORT_EXPORT("Export reports to Excel, PDF, and CSV"),

    ACTIVITY_MANAGE_OWN("Manage personal daily timetable, activities, and notes"),
    AUDIT_VIEW("View system security and administrative audit logs"),
    SYSTEM_ADMIN("Manage system-wide administrative controls");

    private final String description;

    PermissionKey(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
