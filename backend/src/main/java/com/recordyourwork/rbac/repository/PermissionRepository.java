package com.recordyourwork.rbac.repository;

import com.recordyourwork.rbac.entity.PermissionEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<PermissionEntity, Long> {
    Optional<PermissionEntity> findByPermissionKey(String permissionKey);
}
