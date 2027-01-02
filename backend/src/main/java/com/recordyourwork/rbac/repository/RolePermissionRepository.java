package com.recordyourwork.rbac.repository;

import com.recordyourwork.rbac.entity.RolePermissionEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RolePermissionRepository extends JpaRepository<RolePermissionEntity, Long> {

    boolean existsByRoleIdAndPermissionId(Long roleId, Long permissionId);

    @Query("""
            SELECT p.permissionKey FROM PermissionEntity p
            JOIN RolePermissionEntity rp ON rp.permissionId = p.permissionId
            JOIN RoleEntity r ON r.roleId = rp.roleId
            WHERE UPPER(r.roleName) = UPPER(:roleName)
            """)
    List<String> findPermissionKeysByRoleName(@Param("roleName") String roleName);
}
