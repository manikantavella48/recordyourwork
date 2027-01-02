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
        name = "department_hod_history",
        indexes = {
                @Index(name = "idx_hod_hist_dept", columnList = "department_id, assigned_from"),
                @Index(name = "idx_hod_hist_user", columnList = "hod_user_id, assigned_from")
        }
)
public class DepartmentHodHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "history_id")
    private Long historyId;

    @Column(name = "department_id", nullable = false)
    private Long departmentId;

    @Column(name = "hod_user_id", nullable = false)
    private Long hodUserId;

    @Column(name = "assigned_by")
    private Long assignedBy;

    @Column(name = "assigned_from", nullable = false)
    private Instant assignedFrom;

    @Column(name = "assigned_to")
    private Instant assignedTo;

    @Column(name = "remarks", length = 255)
    private String remarks;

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

    public Long getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Long departmentId) {
        this.departmentId = departmentId;
    }

    public Long getHodUserId() {
        return hodUserId;
    }

    public void setHodUserId(Long hodUserId) {
        this.hodUserId = hodUserId;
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

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
