package com.recordyourwork.rbac.repository;

import com.recordyourwork.rbac.entity.RoleEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<RoleEntity, Long> {
    Optional<RoleEntity> findByRoleNameIgnoreCase(String roleName);
}
