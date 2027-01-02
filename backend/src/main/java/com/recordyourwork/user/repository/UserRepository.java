package com.recordyourwork.user.repository;

import com.recordyourwork.user.entity.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByEmployeeIdIgnoreCase(String employeeId);

    boolean existsByEmployeeIdIgnoreCase(String employeeId);

    boolean existsByEmployeeIdIgnoreCaseAndUserIdNot(String employeeId, Long userId);

    List<User> findByDeletedAtIsNullOrderByUserIdAsc();

    List<User> findByDepartmentIdAndDeletedAtIsNullOrderByFullNameAsc(Long departmentId);

    List<User> findByDepartmentIdAndRoleAndDeletedAtIsNullOrderByFullNameAsc(Long departmentId, String role);

    long countByDepartmentIdAndDeletedAtIsNull(Long departmentId);

    long countByDepartmentIdAndRoleAndDeletedAtIsNull(Long departmentId, String role);

    long countByRoleAndDeletedAtIsNull(String role);
}
