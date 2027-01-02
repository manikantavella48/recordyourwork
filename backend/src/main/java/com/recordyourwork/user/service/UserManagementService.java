package com.recordyourwork.user.service;

import com.recordyourwork.auth.entity.AuditLog;
import com.recordyourwork.auth.repository.AuditLogRepository;
import com.recordyourwork.auth.repository.RefreshTokenRepository;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.department.dto.FacultyDepartmentHistoryDto;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import com.recordyourwork.department.repository.DepartmentHodHistoryRepository;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.department.repository.FacultyDepartmentHistoryRepository;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.security.UserPrincipal;
import com.recordyourwork.user.dto.CreateManagedUserRequest;
import com.recordyourwork.user.dto.ManagedUserDto;
import com.recordyourwork.user.dto.TransferDepartmentRequest;
import com.recordyourwork.user.dto.UpdateManagedUserRequest;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.entity.UserSettings;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.repository.UserSettingsRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserManagementService {

    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "INACTIVE", "SUSPENDED", "DEACTIVATED");

    private final UserRepository userRepository;
    private final UserSettingsRepository settingsRepository;
    private final DepartmentRepository departmentRepository;
    private final DepartmentHodHistoryRepository hodHistoryRepository;
    private final FacultyDepartmentHistoryRepository facultyHistoryRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final RbacService rbacService;

    public UserManagementService(
            UserRepository userRepository,
            UserSettingsRepository settingsRepository,
            DepartmentRepository departmentRepository,
            DepartmentHodHistoryRepository hodHistoryRepository,
            FacultyDepartmentHistoryRepository facultyHistoryRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            RbacService rbacService
    ) {
        this.userRepository = userRepository;
        this.settingsRepository = settingsRepository;
        this.departmentRepository = departmentRepository;
        this.hodHistoryRepository = hodHistoryRepository;
        this.facultyHistoryRepository = facultyHistoryRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.rbacService = rbacService;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ManagedUserDto> listUsers(
            UserPrincipal actor,
            String roleFilter,
            Long departmentIdFilter,
            String statusFilter,
            String query,
            int page,
            int size
    ) {
        RoleType actorRole = RoleType.fromString(actor.getRole());
        if (actorRole == RoleType.FACULTY) {
            throw new ForbiddenException("Faculty cannot access user management");
        }

        if (actorRole == RoleType.PRINCIPAL && roleFilter != null && RoleType.fromString(roleFilter) == RoleType.ADMIN) {
            throw new ForbiddenException("Principal cannot access system Admin accounts");
        }

        Long effectiveDeptFilter = departmentIdFilter;
        if (actorRole == RoleType.HOD) {
            Long hodDeptId = rbacService.resolveHodDepartmentId(actor);
            if (hodDeptId == null) {
                throw new ForbiddenException("HOD has no assigned active department");
            }
            if (departmentIdFilter != null && !departmentIdFilter.equals(hodDeptId)) {
                throw new ForbiddenException("HOD cannot view faculty from other departments");
            }
            if (roleFilter != null && RoleType.fromString(roleFilter) != RoleType.FACULTY) {
                throw new ForbiddenException("HOD can view only Faculty accounts in their department");
            }
            effectiveDeptFilter = hodDeptId;
        }

        Map<Long, Department> depts = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(Department::getDepartmentId, d -> d, (a, b) -> a));

        String qLower = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        RoleType parsedRoleFilter = (roleFilter != null && !roleFilter.isBlank())
                ? RoleType.fromString(roleFilter)
                : null;
        String normStatus = (statusFilter != null && !statusFilter.isBlank())
                ? statusFilter.trim().toUpperCase(Locale.ROOT)
                : null;

        Long finalDeptFilter = effectiveDeptFilter;
        List<ManagedUserDto> filtered = userRepository.findByDeletedAtIsNullOrderByUserIdAsc().stream()
                .filter(u -> {
                    RoleType r = RoleType.fromString(u.getRole());
                    if (actorRole == RoleType.PRINCIPAL && r == RoleType.ADMIN) {
                        return false;
                    }
                    if (actorRole == RoleType.HOD && r != RoleType.FACULTY) {
                        return false;
                    }
                    if (parsedRoleFilter != null && r != parsedRoleFilter) {
                        return false;
                    }
                    if (finalDeptFilter != null && !finalDeptFilter.equals(u.getDepartmentId())) {
                        return false;
                    }
                    if (normStatus != null && !normStatus.equalsIgnoreCase(u.getStatus())) {
                        return false;
                    }
                    if (!qLower.isEmpty()) {
                        boolean match = (u.getFullName() != null && u.getFullName().toLowerCase(Locale.ROOT).contains(qLower))
                                || (u.getEmail() != null && u.getEmail().toLowerCase(Locale.ROOT).contains(qLower))
                                || (u.getEmployeeId() != null && u.getEmployeeId().toLowerCase(Locale.ROOT).contains(qLower))
                                || (u.getDesignation() != null && u.getDesignation().toLowerCase(Locale.ROOT).contains(qLower));
                        if (!match) {
                            return false;
                        }
                    }
                    return true;
                })
                .sorted(Comparator.comparing(User::getUserId))
                .map(u -> toDto(u, depts))
                .toList();

        int safePage = Math.max(0, page);
        int safeSize = Math.min(200, Math.max(1, size));
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        var pageObj = new PageImpl<>(filtered.subList(from, to), PageRequest.of(safePage, safeSize), filtered.size());
        return PagedResponse.from(pageObj);
    }

    @Transactional(readOnly = true)
    public ManagedUserDto getUser(UserPrincipal actor, Long targetUserId) {
        User user = requireActiveUser(targetUserId);
        rbacService.assertCanViewUser(actor, user);
        return toDto(user, loadDepartmentMap());
    }

    @Transactional(readOnly = true)
    public List<FacultyDepartmentHistoryDto> getDepartmentHistory(UserPrincipal actor, Long targetUserId) {
        User user = requireActiveUser(targetUserId);
        rbacService.assertCanViewUser(actor, user);
        Map<Long, Department> depts = loadDepartmentMap();
        return facultyHistoryRepository.findByUserIdOrderByAssignedFromDesc(targetUserId).stream()
                .map(h -> {
                    Department d = depts.get(h.getDepartmentId());
                    return new FacultyDepartmentHistoryDto(
                            h.getHistoryId(),
                            h.getUserId(),
                            h.getDepartmentId(),
                            d != null ? d.getDepartmentCode() : null,
                            d != null ? d.getDepartmentName() : null,
                            h.getAssignedBy(),
                            h.getAssignedFrom(),
                            h.getAssignedTo(),
                            h.getTransferReason()
                    );
                })
                .toList();
    }

    @Transactional
    public ManagedUserDto createUser(UserPrincipal actor, CreateManagedUserRequest request) {
        RoleType targetRole = parseStrictRole(request.role());
        Long resolvedDeptId = request.departmentId();
        if (RoleType.fromString(actor.getRole()) == RoleType.HOD && resolvedDeptId == null) {
            resolvedDeptId = rbacService.resolveHodDepartmentId(actor);
        }

        rbacService.assertCanManageTargetUser(actor, targetRole, resolvedDeptId);
        validatePasswordStrength(request.password());

        String canonicalEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(canonicalEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        String empId = trimToNull(request.employeeId());
        if (empId != null && userRepository.existsByEmployeeIdIgnoreCase(empId)) {
            throw new ConflictException("Employee ID already exists: " + empId);
        }

        if (targetRole == RoleType.FACULTY) {
            if (resolvedDeptId == null) {
                boolean allowedException = Boolean.TRUE.equals(request.allowUnassignedException())
                        && RoleType.fromString(actor.getRole()) != RoleType.HOD
                        && request.exceptionReason() != null
                        && !request.exceptionReason().isBlank();
                if (!allowedException) {
                    throw new BadRequestException("Faculty accounts must be assigned to an active department");
                }
            } else {
                requireActiveDepartment(resolvedDeptId);
            }
        } else if (resolvedDeptId != null) {
            requireActiveDepartment(resolvedDeptId);
        }

        User user = new User();
        user.setEmployeeId(empId);
        user.setFullName(request.fullName().trim());
        user.setEmail(canonicalEmail);
        user.setMobileNumber(trimToNull(request.mobileNumber()));
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(targetRole.name());
        user.setDepartmentId(resolvedDeptId);
        user.setDesignation(trimToNull(request.designation()));
        user.setDateOfJoining(request.dateOfJoining());
        user.setStatus(normalizeStatus(request.status()));
        user.setEmailVerified(true);
        user = userRepository.saveAndFlush(user);

        UserSettings settings = new UserSettings();
        settings.setUserId(user.getUserId());
        settings.setTimezone("Asia/Kolkata");
        settingsRepository.save(settings);

        Instant now = Instant.now();
        if (targetRole == RoleType.FACULTY && resolvedDeptId != null) {
            recordFacultyHistory(user.getUserId(), resolvedDeptId, actor.getUserId(), now, "Initial department assignment");
        } else if (targetRole == RoleType.HOD && resolvedDeptId != null) {
            Department dept = requireActiveDepartment(resolvedDeptId);
            if (dept.getHodUserId() == null) {
                dept.setHodUserId(user.getUserId());
                departmentRepository.save(dept);
                var hist = new com.recordyourwork.department.entity.DepartmentHodHistory();
                hist.setDepartmentId(resolvedDeptId);
                hist.setHodUserId(user.getUserId());
                hist.setAssignedBy(actor.getUserId());
                hist.setAssignedFrom(now);
                hist.setRemarks("Assigned on HOD account creation");
                hodHistoryRepository.save(hist);
            }
        }

        logAudit(actor.getUserId(), "USER_CREATED", "USER", String.valueOf(user.getUserId()),
                "Created " + targetRole.name() + " user " + user.getEmail()
                        + (resolvedDeptId != null ? " in department #" + resolvedDeptId : ""));

        return toDto(user, loadDepartmentMap());
    }

    @Transactional
    public ManagedUserDto updateUser(UserPrincipal actor, Long targetUserId, UpdateManagedUserRequest request) {
        User target = requireActiveUser(targetUserId);
        RoleType currentRole = RoleType.fromString(target.getRole());
        RoleType nextRole = request.role() != null && !request.role().isBlank()
                ? parseStrictRole(request.role())
                : currentRole;

        Long nextDeptId = request.departmentId() != null ? request.departmentId() : target.getDepartmentId();

        // Check permissions against BOTH current and target states
        rbacService.assertCanManageTargetUser(actor, currentRole, target.getDepartmentId());
        rbacService.assertCanManageTargetUser(actor, nextRole, nextDeptId);

        if (RoleType.fromString(actor.getRole()) == RoleType.HOD && !Objects.equals(nextDeptId, target.getDepartmentId())) {
            throw new ForbiddenException("HOD cannot transfer faculty to another department");
        }

        if (request.email() != null && !request.email().isBlank()) {
            String nextEmail = request.email().trim().toLowerCase(Locale.ROOT);
            if (!nextEmail.equalsIgnoreCase(target.getEmail()) && userRepository.existsByEmailIgnoreCase(nextEmail)) {
                throw new ConflictException("Email already in use: " + nextEmail);
            }
            target.setEmail(nextEmail);
        }

        if (request.employeeId() != null) {
            String nextEmp = trimToNull(request.employeeId());
            if (nextEmp != null && userRepository.existsByEmployeeIdIgnoreCaseAndUserIdNot(nextEmp, targetUserId)) {
                throw new ConflictException("Employee ID already exists: " + nextEmp);
            }
            target.setEmployeeId(nextEmp);
        }

        if (request.fullName() != null && !request.fullName().isBlank()) {
            target.setFullName(request.fullName().trim());
        }
        if (request.mobileNumber() != null) {
            target.setMobileNumber(trimToNull(request.mobileNumber()));
        }
        if (request.designation() != null) {
            target.setDesignation(trimToNull(request.designation()));
        }
        if (request.dateOfJoining() != null) {
            target.setDateOfJoining(request.dateOfJoining());
        }
        if (request.status() != null && !request.status().isBlank()) {
            String st = normalizeStatus(request.status());
            if (actor.getUserId().equals(targetUserId) && !"ACTIVE".equals(st)) {
                throw new BadRequestException("Cannot deactivate your own active session");
            }
            target.setStatus(st);
            if (!"ACTIVE".equals(st)) {
                refreshTokenRepository.revokeAllForUser(targetUserId, Instant.now());
            }
        }

        target.setRole(nextRole.name());

        if (!Objects.equals(nextDeptId, target.getDepartmentId())) {
            if (nextDeptId != null) {
                requireActiveDepartment(nextDeptId);
            }
            if (nextRole == RoleType.FACULTY && nextDeptId != null) {
                Instant now = Instant.now();
                closeActiveFacultyHistory(targetUserId, now);
                recordFacultyHistory(targetUserId, nextDeptId, actor.getUserId(), now, "Updated via user management");
            }
            target.setDepartmentId(nextDeptId);
        }

        target = userRepository.saveAndFlush(target);
        logAudit(actor.getUserId(), "USER_UPDATED", "USER", String.valueOf(targetUserId),
                "Updated user " + target.getEmail() + " (role=" + target.getRole() + ", dept=" + target.getDepartmentId() + ")");

        return toDto(target, loadDepartmentMap());
    }

    @Transactional
    public ManagedUserDto transferDepartment(
            UserPrincipal actor,
            Long targetUserId,
            TransferDepartmentRequest request
    ) {
        rbacService.assertCanTransferDepartment(actor);
        User target = requireActiveUser(targetUserId);
        RoleType targetRole = RoleType.fromString(target.getRole());

        if (RoleType.fromString(actor.getRole()) == RoleType.PRINCIPAL && targetRole == RoleType.ADMIN) {
            throw new ForbiddenException("Principal cannot modify Admin accounts");
        }
        if (targetRole != RoleType.FACULTY) {
            throw new BadRequestException("Department transfer endpoint applies to FACULTY accounts; use department HOD assignment for HODs");
        }

        Department nextDept = requireActiveDepartment(request.departmentId());
        if (Objects.equals(target.getDepartmentId(), nextDept.getDepartmentId())) {
            throw new BadRequestException("Faculty is already assigned to " + nextDept.getDepartmentCode());
        }

        Long oldDeptId = target.getDepartmentId();
        Instant now = Instant.now();
        closeActiveFacultyHistory(targetUserId, now);
        recordFacultyHistory(
                targetUserId,
                nextDept.getDepartmentId(),
                actor.getUserId(),
                now,
                request.transferReason() != null && !request.transferReason().isBlank()
                        ? request.transferReason().trim()
                        : "Transferred to " + nextDept.getDepartmentCode()
        );

        target.setDepartmentId(nextDept.getDepartmentId());
        target = userRepository.saveAndFlush(target);

        logAudit(actor.getUserId(), "USER_DEPARTMENT_TRANSFERRED", "USER", String.valueOf(targetUserId),
                "Transferred faculty " + target.getEmail() + " from dept #" + oldDeptId + " to " + nextDept.getDepartmentCode());

        return toDto(target, loadDepartmentMap());
    }

    @Transactional
    public ManagedUserDto updateUserStatus(UserPrincipal actor, Long targetUserId, String status) {
        if (actor.getUserId().equals(targetUserId)) {
            throw new BadRequestException("Cannot change your own active account status");
        }
        User target = requireActiveUser(targetUserId);
        rbacService.assertCanManageTargetUser(actor, RoleType.fromString(target.getRole()), target.getDepartmentId());

        String normalized = normalizeStatus(status);
        target.setStatus(normalized);
        userRepository.saveAndFlush(target);

        if (!"ACTIVE".equals(normalized)) {
            refreshTokenRepository.revokeAllForUser(targetUserId, Instant.now());
        }

        logAudit(actor.getUserId(), "USER_STATUS_CHANGED", "USER", String.valueOf(targetUserId),
                "Status changed to " + normalized + " for " + target.getEmail());

        return toDto(target, loadDepartmentMap());
    }

    @Transactional
    public void resetUserPassword(UserPrincipal actor, Long targetUserId, String newPassword) {
        User target = requireActiveUser(targetUserId);
        rbacService.assertCanManageTargetUser(actor, RoleType.fromString(target.getRole()), target.getDepartmentId());
        validatePasswordStrength(newPassword);

        target.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.saveAndFlush(target);
        refreshTokenRepository.revokeAllForUser(targetUserId, Instant.now());

        logAudit(actor.getUserId(), "USER_PASSWORD_RESET", "USER", String.valueOf(targetUserId),
                "Password reset for " + target.getEmail());
    }

    @Transactional
    public void deleteUser(UserPrincipal actor, Long targetUserId) {
        if (actor.getUserId().equals(targetUserId)) {
            throw new BadRequestException("Cannot delete your own active account");
        }
        User target = requireActiveUser(targetUserId);
        rbacService.assertCanManageTargetUser(actor, RoleType.fromString(target.getRole()), target.getDepartmentId());

        Instant now = Instant.now();
        departmentRepository.findByHodUserIdAndDeletedAtIsNull(targetUserId).ifPresent(dept -> {
            hodHistoryRepository.findFirstByDepartmentIdAndAssignedToIsNullOrderByAssignedFromDesc(dept.getDepartmentId())
                    .ifPresent(h -> {
                        h.setAssignedTo(now);
                        hodHistoryRepository.save(h);
                    });
            dept.setHodUserId(null);
            departmentRepository.save(dept);
        });

        closeActiveFacultyHistory(targetUserId, now);
        target.setStatus("DEACTIVATED");
        target.setDeletedAt(now);
        userRepository.saveAndFlush(target);
        refreshTokenRepository.revokeAllForUser(targetUserId, now);

        logAudit(actor.getUserId(), "USER_DELETED", "USER", String.valueOf(targetUserId),
                "Deactivated & soft-deleted user " + target.getEmail() + " (" + target.getRole() + ")");
    }

    private User requireActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Department requireActiveDepartment(Long deptId) {
        Department d = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(deptId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        if (!"ACTIVE".equalsIgnoreCase(d.getStatus())) {
            throw new BadRequestException("Department " + d.getDepartmentCode() + " is not ACTIVE");
        }
        return d;
    }

    private void closeActiveFacultyHistory(Long userId, Instant when) {
        facultyHistoryRepository.findFirstByUserIdAndAssignedToIsNullOrderByAssignedFromDesc(userId)
                .ifPresent(h -> {
                    h.setAssignedTo(when);
                    facultyHistoryRepository.save(h);
                });
    }

    private void recordFacultyHistory(Long userId, Long deptId, Long actorId, Instant when, String reason) {
        FacultyDepartmentHistory hist = new FacultyDepartmentHistory();
        hist.setUserId(userId);
        hist.setDepartmentId(deptId);
        hist.setAssignedBy(actorId);
        hist.setAssignedFrom(when);
        hist.setTransferReason(reason);
        facultyHistoryRepository.save(hist);
    }

    private RoleType parseStrictRole(String raw) {
        RoleType parsed = RoleType.fromString(raw);
        if (parsed == null) {
            throw new BadRequestException("Invalid role: " + raw + ". Must be ADMIN, PRINCIPAL, HOD, or FACULTY");
        }
        return parsed;
    }

    private String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "ACTIVE";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(upper)) {
            throw new BadRequestException("Unsupported status: " + raw);
        }
        return upper;
    }

    private void validatePasswordStrength(String password) {
        if (password == null || password.length() < 8 || password.length() > 72) {
            throw new BadRequestException("Password must be between 8 and 72 characters");
        }
        boolean hasUpper = password.chars().anyMatch(Character::isUpperCase);
        boolean hasLower = password.chars().anyMatch(Character::isLowerCase);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasUpper || !hasLower || !hasDigit) {
            throw new BadRequestException(
                    "Password must contain at least one uppercase letter, one lowercase letter, and one digit");
        }
    }

    private Map<Long, Department> loadDepartmentMap() {
        return departmentRepository.findAll().stream()
                .collect(Collectors.toMap(Department::getDepartmentId, d -> d, (a, b) -> a));
    }

    private ManagedUserDto toDto(User u, Map<Long, Department> depts) {
        Department d = u.getDepartmentId() != null ? depts.get(u.getDepartmentId()) : null;
        return new ManagedUserDto(
                u.getUserId(),
                u.getEmployeeId(),
                u.getFullName(),
                u.getEmail(),
                u.getMobileNumber(),
                RoleType.normalizeName(u.getRole()),
                u.getDepartmentId(),
                d != null ? d.getDepartmentCode() : null,
                d != null ? d.getDepartmentName() : null,
                u.getDesignation(),
                u.getDateOfJoining(),
                u.getStatus(),
                u.isEmailVerified(),
                u.getCreatedAt(),
                u.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }

    private void logAudit(Long actorId, String eventType, String targetType, String targetId, String details) {
        AuditLog log = new AuditLog();
        log.setActorUserId(actorId);
        log.setEventType(eventType);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetails(details != null && details.length() > 500 ? details.substring(0, 500) : details);
        auditLogRepository.save(log);
    }
}
