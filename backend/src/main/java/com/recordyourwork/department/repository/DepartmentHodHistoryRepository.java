package com.recordyourwork.department.repository;

import com.recordyourwork.department.entity.DepartmentHodHistory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentHodHistoryRepository extends JpaRepository<DepartmentHodHistory, Long> {

    Optional<DepartmentHodHistory> findFirstByDepartmentIdAndAssignedToIsNullOrderByAssignedFromDesc(Long departmentId);

    Optional<DepartmentHodHistory> findFirstByHodUserIdAndAssignedToIsNullOrderByAssignedFromDesc(Long hodUserId);

    List<DepartmentHodHistory> findByDepartmentIdOrderByAssignedFromDesc(Long departmentId);
}
