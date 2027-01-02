package com.recordyourwork.department.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(
        name = "faculty_department_history",
        indexes = {
                @Index(name = "idx_fac_hist_user", columnList = "user_id, assigned_from"),
                @Index(name = "idx_fac_hist_dept", columnList = "department_id, assigned_from")
        }
)
public class FacultyDepartmentHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "history_id")
    private Long historyId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "department_id", nullable = false)
    private Long departmentId;

    @Column(name = "assigned_by")
    private Long assignedBy;

    @Column(name = "assigned_from", nullable = false)
    private Instant assignedFrom;

    @Column(name = "assigned_to")
    private Instant assignedTo;

    @Column(name = "transfer_reason", length = 255)
    private String transferReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
        if (this.assignedFrom == null) {
            this.assignedFrom = this.createdAt;
        }
    }

    public Long getHistoryId() {
        return historyId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Long departmentId) {
        this.departmentId = departmentId;
    }

    public Long getAssignedBy() {
        return assignedBy;
    }

    public void setAssignedBy(Long assignedBy) {
        this.assignedBy = assignedBy;
    }

    public Instant getAssignedFrom() {
        return assignedFrom;
    }

    public void setAssignedFrom(Instant assignedFrom) {
        this.assignedFrom = assignedFrom;
    }

    public Instant getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(Instant assignedTo) {
        this.assignedTo = assignedTo;
    }

    public String getTransferReason() {
        return transferReason;
    }

    public void setTransferReason(String transferReason) {
        this.transferReason = transferReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
