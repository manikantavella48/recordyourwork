package com.recordyourwork.department.repository;

import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FacultyDepartmentHistoryRepository extends JpaRepository<FacultyDepartmentHistory, Long> {

    Optional<FacultyDepartmentHistory> findFirstByUserIdAndAssignedToIsNullOrderByAssignedFromDesc(Long userId);

    List<FacultyDepartmentHistory> findByUserIdOrderByAssignedFromDesc(Long userId);

    List<FacultyDepartmentHistory> findByDepartmentIdOrderByAssignedFromDesc(Long departmentId);

    long countByDepartmentId(Long departmentId);
}
