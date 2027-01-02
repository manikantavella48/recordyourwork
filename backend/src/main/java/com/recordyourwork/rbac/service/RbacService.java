package com.recordyourwork.rbac.service;

import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.rbac.model.PermissionKey;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.security.UserPrincipal;
import com.recordyourwork.user.entity.User;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class RbacService {

    private static final Map<RoleType, Set<PermissionKey>> ROLE_PERMISSION_MATRIX = new EnumMap<>(RoleType.class);

    static {
        ROLE_PERMISSION_MATRIX.put(RoleType.ADMIN, EnumSet.allOf(PermissionKey.class));

        ROLE_PERMISSION_MATRIX.put(RoleType.PRINCIPAL, EnumSet.of(
                PermissionKey.DEPARTMENT_VIEW_ALL,
                PermissionKey.DEPARTMENT_MANAGE,
                PermissionKey.DEPARTMENT_ASSIGN_HOD,
                PermissionKey.USER_VIEW_ALL,
                PermissionKey.USER_MANAGE_HOD,
                PermissionKey.USER_MANAGE_FACULTY,
                PermissionKey.USER_TRANSFER_DEPARTMENT,
                PermissionKey.USER_STATUS_MANAGE,
                PermissionKey.REPORT_INSTITUTION,
                PermissionKey.REPORT_DEPARTMENT,
                PermissionKey.REPORT_FACULTY,
                PermissionKey.REPORT_PERSONAL,
                PermissionKey.REPORT_EXPORT,
                PermissionKey.ACTIVITY_MANAGE_OWN
        ));

        ROLE_PERMISSION_MATRIX.put(RoleType.HOD, EnumSet.of(
                PermissionKey.DEPARTMENT_VIEW_OWN,
                PermissionKey.USER_VIEW_DEPARTMENT,
                PermissionKey.USER_MANAGE_DEPARTMENT_FACULTY,
                PermissionKey.USER_STATUS_MANAGE,
                PermissionKey.REPORT_DEPARTMENT,
                PermissionKey.REPORT_FACULTY,
                PermissionKey.REPORT_PERSONAL,
                PermissionKey.REPORT_EXPORT,
                PermissionKey.ACTIVITY_MANAGE_OWN
        ));

        ROLE_PERMISSION_MATRIX.put(RoleType.FACULTY, EnumSet.of(
                PermissionKey.REPORT_PERSONAL,
                PermissionKey.REPORT_EXPORT,
                PermissionKey.ACTIVITY_MANAGE_OWN
        ));
    }

    private final DepartmentRepository departmentRepository;

    public RbacService(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    public Set<PermissionKey> getPermissionsForRole(RoleType role) {
        if (role == null) {
            return EnumSet.noneOf(PermissionKey.class);
        }
        return ROLE_PERMISSION_MATRIX.getOrDefault(role, EnumSet.noneOf(PermissionKey.class));
    }

    public List<String> getPermissionNamesForRole(String rawRole) {
        RoleType role = RoleType.fromString(rawRole);
        return getPermissionsForRole(role).stream().map(Enum::name).sorted().toList();
    }

    public boolean hasPermission(String rawRole, PermissionKey permission) {
        RoleType role = RoleType.fromString(rawRole);
        return getPermissionsForRole(role).contains(permission);
    }

    public Long resolveHodDepartmentId(UserPrincipal actor) {
        if (actor == null) {
            return null;
        }
        if (actor.getDepartmentId() != null) {
            return actor.getDepartmentId();
        }
        return departmentRepository.findByHodUserIdAndDeletedAtIsNull(actor.getUserId())
                .map(Department::getDepartmentId)
                .orElse(null);
    }

    public void assertCanViewDepartment(UserPrincipal actor, Long departmentId) {
        RoleType role = RoleType.fromString(actor.getRole());
        if (role == RoleType.ADMIN || role == RoleType.PRINCIPAL) {
            return;
        }
        if (role == RoleType.HOD) {
            Long hodDeptId = resolveHodDepartmentId(actor);
            if (hodDeptId != null && hodDeptId.equals(departmentId)) {
                return;
            }
        }
        throw new ForbiddenException("You do not have permission to access this department");
    }

    public void assertCanManageDepartments(UserPrincipal actor) {
        RoleType role = RoleType.fromString(actor.getRole());
        if (role != RoleType.ADMIN && role != RoleType.PRINCIPAL) {
            throw new ForbiddenException("Only Admin or Principal can manage departments");
        }
    }

    public void assertCanViewInstitutionReports(UserPrincipal actor) {
        RoleType role = RoleType.fromString(actor.getRole());
        if (role != RoleType.ADMIN && role != RoleType.PRINCIPAL) {
            throw new ForbiddenException("Only Admin or Principal can view institution-wide reports");
        }
    }

    public void assertCanViewFacultyReport(UserPrincipal actor, User targetUser) {
        RoleType actorRole = RoleType.fromString(actor.getRole());
        if (actorRole == RoleType.ADMIN) {
            return;
        }
        if (actorRole == RoleType.PRINCIPAL) {
            if (RoleType.fromString(targetUser.getRole()) == RoleType.ADMIN) {
                throw new ForbiddenException("Principal cannot access system Admin accounts");
            }
            return;
        }
        if (actorRole == RoleType.HOD) {
            if (actor.getUserId().equals(targetUser.getUserId())) {
                return;
            }
            Long hodDeptId = resolveHodDepartmentId(actor);
            RoleType targetRole = RoleType.fromString(targetUser.getRole());
            if (hodDeptId != null
                    && hodDeptId.equals(targetUser.getDepartmentId())
                    && targetRole == RoleType.FACULTY) {
                return;
            }
            throw new ForbiddenException("HOD can view work-hour reports only for faculty in their assigned department");
        }
        if (actor.getUserId().equals(targetUser.getUserId())) {
            return;
        }
        throw new ForbiddenException("Faculty can view only their own work-hour records");
    }

    public void assertCanViewUser(UserPrincipal actor, User target) {
        RoleType actorRole = RoleType.fromString(actor.getRole());
        RoleType targetRole = RoleType.fromString(target.getRole());
        if (actor.getUserId().equals(target.getUserId())) {
            return;
        }
        if (actorRole == RoleType.ADMIN) {
            return;
        }
        if (actorRole == RoleType.PRINCIPAL) {
            if (targetRole == RoleType.ADMIN) {
                throw new ForbiddenException("Principal cannot access system Admin accounts");
            }
            return;
        }
        if (actorRole == RoleType.HOD) {
            Long hodDeptId = resolveHodDepartmentId(actor);
            if (targetRole == RoleType.FACULTY && hodDeptId != null && hodDeptId.equals(target.getDepartmentId())) {
                return;
            }
            throw new ForbiddenException("HOD can view only faculty belonging to their assigned department");
        }
        throw new ForbiddenException("You do not have permission to view this user");
    }

    public void assertCanManageTargetUser(UserPrincipal actor, RoleType targetRole, Long targetDepartmentId) {
        RoleType actorRole = RoleType.fromString(actor.getRole());
        if (actorRole == RoleType.ADMIN) {
            return;
        }
        if (actorRole == RoleType.PRINCIPAL) {
            if (targetRole == RoleType.ADMIN) {
                throw new ForbiddenException("Principal cannot create or modify Admin accounts");
            }
            return;
        }
        if (actorRole == RoleType.HOD) {
            Long hodDeptId = resolveHodDepartmentId(actor);
            if (targetRole != RoleType.FACULTY) {
                throw new ForbiddenException("HOD can manage only Faculty accounts");
            }
            if (hodDeptId == null || !hodDeptId.equals(targetDepartmentId)) {
                throw new ForbiddenException("HOD can manage faculty only within their assigned department");
            }
            return;
        }
        throw new ForbiddenException("You do not have permission to manage user accounts");
    }

    public void assertCanTransferDepartment(UserPrincipal actor) {
        RoleType actorRole = RoleType.fromString(actor.getRole());
        if (actorRole != RoleType.ADMIN && actorRole != RoleType.PRINCIPAL) {
            throw new ForbiddenException("Only Admin or Principal can transfer faculty between departments");
        }
    }
}
