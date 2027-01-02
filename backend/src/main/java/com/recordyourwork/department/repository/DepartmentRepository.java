package com.recordyourwork.department.repository;

import com.recordyourwork.department.entity.Department;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    List<Department> findByDeletedAtIsNullOrderByDepartmentCodeAsc();

    Optional<Department> findByDepartmentIdAndDeletedAtIsNull(Long departmentId);

    Optional<Department> findByDepartmentCodeIgnoreCase(String departmentCode);

    Optional<Department> findByHodUserIdAndDeletedAtIsNull(Long hodUserId);

    boolean existsByDepartmentCodeIgnoreCase(String departmentCode);

    boolean existsByDepartmentCodeIgnoreCaseAndDepartmentIdNot(String departmentCode, Long departmentId);

    long countByDeletedAtIsNull();
}
