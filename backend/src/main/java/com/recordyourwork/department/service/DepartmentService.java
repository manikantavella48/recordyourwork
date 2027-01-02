package com.recordyourwork.department.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.auth.entity.AuditLog;
import com.recordyourwork.auth.repository.AuditLogRepository;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.department.dto.AssignHodRequest;
import com.recordyourwork.department.dto.DepartmentDto;
import com.recordyourwork.department.dto.DepartmentHodHistoryDto;
import com.recordyourwork.department.dto.DepartmentRequest;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.entity.DepartmentHodHistory;
import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import com.recordyourwork.department.repository.DepartmentHodHistoryRepository;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.department.repository.FacultyDepartmentHistoryRepository;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.report.service.WorkHourCalculator;
import com.recordyourwork.security.UserPrincipal;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentService {

    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "INACTIVE");

    private final DepartmentRepository departmentRepository;
    private final DepartmentHodHistoryRepository hodHistoryRepository;
    private final FacultyDepartmentHistoryRepository facultyHistoryRepository;
    private final UserRepository userRepository;
    private final ActivityRepository activityRepository;
    private final AuditLogRepository auditLogRepository;
    private final RbacService rbacService;
    private final WorkHourCalculator workHourCalculator;

    public DepartmentService(
            DepartmentRepository departmentRepository,
            DepartmentHodHistoryRepository hodHistoryRepository,
            FacultyDepartmentHistoryRepository facultyHistoryRepository,
            UserRepository userRepository,
            ActivityRepository activityRepository,
            AuditLogRepository auditLogRepository,
            RbacService rbacService,
            WorkHourCalculator workHourCalculator
    ) {
        this.departmentRepository = departmentRepository;
        this.hodHistoryRepository = hodHistoryRepository;
        this.facultyHistoryRepository = facultyHistoryRepository;
        this.userRepository = userRepository;
        this.activityRepository = activityRepository;
        this.auditLogRepository = auditLogRepository;
        this.rbacService = rbacService;
        this.workHourCalculator = workHourCalculator;
    }

    @Transactional(readOnly = true)
    public List<DepartmentDto> listDepartments(UserPrincipal actor) {
        RoleType role = RoleType.fromString(actor.getRole());
        List<Department> departments;
        if (role == RoleType.ADMIN || role == RoleType.PRINCIPAL) {
            departments = departmentRepository.findByDeletedAtIsNullOrderByDepartmentCodeAsc();
        } else {
            rbacService.assertCanViewDepartment(actor, rbacService.resolveHodDepartmentId(actor));
            Long ownDeptId = rbacService.resolveHodDepartmentId(actor);
            departments = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(ownDeptId)
                    .map(List::of)
                    .orElse(List.of());
        }

        List<User> allActiveUsers = userRepository.findByDeletedAtIsNullOrderByUserIdAsc();
        Map<Long, User> userById = allActiveUsers.stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));
        Map<Long, Long> userCurrentDept = allActiveUsers.stream()
                .filter(u -> u.getDepartmentId() != null)
                .collect(Collectors.toMap(User::getUserId, User::getDepartmentId, (a, b) -> a));

        List<Activity> allActivities = activityRepository.findAllActiveBetween(
                LocalDate.of(2000, 1, 1), LocalDate.of(2099, 12, 31));
        Map<Long, List<FacultyDepartmentHistory>> histByUser = facultyHistoryRepository.findAll().stream()
                .collect(Collectors.groupingBy(FacultyDepartmentHistory::getUserId));

        return departments.stream()
                .map(d -> toDto(d, userById, allActiveUsers, allActivities, histByUser, userCurrentDept))
                .toList();
    }

    @Transactional(readOnly = true)
    public DepartmentDto getDepartment(UserPrincipal actor, Long departmentId) {
        rbacService.assertCanViewDepartment(actor, departmentId);
        Department dept = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));

        List<User> allActiveUsers = userRepository.findByDeletedAtIsNullOrderByUserIdAsc();
        Map<Long, User> userById = allActiveUsers.stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));
        Map<Long, Long> userCurrentDept = allActiveUsers.stream()
                .filter(u -> u.getDepartmentId() != null)
                .collect(Collectors.toMap(User::getUserId, User::getDepartmentId, (a, b) -> a));
        List<Activity> allActivities = activityRepository.findAllActiveBetween(
                LocalDate.of(2000, 1, 1), LocalDate.of(2099, 12, 31));
        Map<Long, List<FacultyDepartmentHistory>> histByUser = facultyHistoryRepository.findAll().stream()
                .collect(Collectors.groupingBy(FacultyDepartmentHistory::getUserId));

        return toDto(dept, userById, allActiveUsers, allActivities, histByUser, userCurrentDept);
    }

    @Transactional(readOnly = true)
    public List<DepartmentHodHistoryDto> getHodHistory(UserPrincipal actor, Long departmentId) {
        rbacService.assertCanViewDepartment(actor, departmentId);
        departmentRepository.findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        Map<Long, User> users = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));

        return hodHistoryRepository.findByDepartmentIdOrderByAssignedFromDesc(departmentId).stream()
                .map(h -> {
                    User hod = users.get(h.getHodUserId());
                    return new DepartmentHodHistoryDto(
                            h.getHistoryId(),
                            h.getDepartmentId(),
                            h.getHodUserId(),
                            hod != null ? hod.getFullName() : "User #" + h.getHodUserId(),
                            hod != null ? hod.getEmail() : null,
                            h.getAssignedBy(),
                            h.getAssignedFrom(),
                            h.getAssignedTo(),
                            h.getRemarks()
                    );
                })
                .toList();
    }

    @Transactional
    public DepartmentDto createDepartment(UserPrincipal actor, DepartmentRequest request) {
        rbacService.assertCanManageDepartments(actor);
        String code = normalizeCode(request.departmentCode());
        if (departmentRepository.existsByDepartmentCodeIgnoreCase(code)) {
            throw new ConflictException("Department code already exists: " + code);
        }

        Department dept = new Department();
        dept.setDepartmentCode(code);
        dept.setDepartmentName(request.departmentName().trim());
        dept.setDescription(trimToNull(request.description()));
        dept.setStatus(normalizeStatus(request.status()));
        dept = departmentRepository.saveAndFlush(dept);

        logAudit(actor.getUserId(), "DEPARTMENT_CREATED", "DEPARTMENT",
                String.valueOf(dept.getDepartmentId()),
                "Created department " + dept.getDepartmentCode() + " - " + dept.getDepartmentName());

        if (request.hodUserId() != null) {
            return assignHod(actor, dept.getDepartmentId(),
                    new AssignHodRequest(request.hodUserId(), "Initial HOD assignment", false));
        }
        return getDepartment(actor, dept.getDepartmentId());
    }

    @Transactional
    public DepartmentDto updateDepartment(UserPrincipal actor, Long departmentId, DepartmentRequest request) {
        rbacService.assertCanManageDepartments(actor);
        Department dept = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));

        String code = normalizeCode(request.departmentCode());
        if (departmentRepository.existsByDepartmentCodeIgnoreCaseAndDepartmentIdNot(code, departmentId)) {
            throw new ConflictException("Duplicate department code: " + code);
        }

        String before = dept.getDepartmentCode() + " / " + dept.getDepartmentName() + " / " + dept.getStatus();
        dept.setDepartmentCode(code);
        dept.setDepartmentName(request.departmentName().trim());
        dept.setDescription(trimToNull(request.description()));
        if (request.status() != null && !request.status().isBlank()) {
            dept.setStatus(normalizeStatus(request.status()));
        }
        departmentRepository.saveAndFlush(dept);

        logAudit(actor.getUserId(), "DEPARTMENT_UPDATED", "DEPARTMENT",
                String.valueOf(departmentId),
                "Updated department from [" + before + "] to [" + dept.getDepartmentCode() + " / " + dept.getDepartmentName() + " / " + dept.getStatus() + "]");

        if (request.hodUserId() != null && !request.hodUserId().equals(dept.getHodUserId())) {
            return assignHod(actor, departmentId,
                    new AssignHodRequest(request.hodUserId(), "Updated HOD assignment", false));
        }
        return getDepartment(actor, departmentId);
    }

    @Transactional
    public DepartmentDto assignHod(UserPrincipal actor, Long departmentId, AssignHodRequest request) {
        rbacService.assertCanManageDepartments(actor);
        Department dept = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));

        Instant now = Instant.now();
        Long previousHodId = dept.getHodUserId();
        Long nextHodId = request != null ? request.hodUserId() : null;

        if (nextHodId == null) {
            if (previousHodId != null) {
                closeActiveHodHistory(departmentId, now);
                dept.setHodUserId(null);
                departmentRepository.saveAndFlush(dept);
                logAudit(actor.getUserId(), "DEPARTMENT_HOD_UNASSIGNED", "DEPARTMENT",
                        String.valueOf(departmentId),
                        "Unassigned HOD user #" + previousHodId + " from " + dept.getDepartmentCode());
            }
            return getDepartment(actor, departmentId);
        }

        User nextHod = userRepository.findById(nextHodId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("HOD user not found"));

        if (RoleType.fromString(nextHod.getRole()) != RoleType.HOD) {
            throw new BadRequestException("Assigned user must have the HOD role");
        }
        if (!"ACTIVE".equalsIgnoreCase(nextHod.getStatus())) {
            throw new BadRequestException("Assigned HOD account must be ACTIVE");
        }

        Optional<Department> existingManagedDept = departmentRepository.findByHodUserIdAndDeletedAtIsNull(nextHodId);
        if (existingManagedDept.isPresent() && !existingManagedDept.get().getDepartmentId().equals(departmentId)) {
            Department prevDept = existingManagedDept.get();
            if (!Boolean.TRUE.equals(request.reassignFromPreviousDepartment())) {
                throw new ConflictException(
                        "This HOD is already assigned to department " + prevDept.getDepartmentCode()
                                + ". Unassign or replace that department's HOD first.",
                        Map.of(
                                "existingDepartmentId", prevDept.getDepartmentId(),
                                "existingDepartmentCode", prevDept.getDepartmentCode()
                        )
                );
            }
            closeActiveHodHistory(prevDept.getDepartmentId(), now);
            prevDept.setHodUserId(null);
            departmentRepository.save(prevDept);
        }

        if (!Objects.equals(previousHodId, nextHodId)) {
            closeActiveHodHistory(departmentId, now);
            DepartmentHodHistory hist = new DepartmentHodHistory();
            hist.setDepartmentId(departmentId);
            hist.setHodUserId(nextHodId);
            hist.setAssignedBy(actor.getUserId());
            hist.setAssignedFrom(now);
            hist.setRemarks(request.remarks() != null ? request.remarks().trim() : "HOD assigned");
            hodHistoryRepository.save(hist);
        }

        dept.setHodUserId(nextHodId);
        departmentRepository.saveAndFlush(dept);

        nextHod.setDepartmentId(departmentId);
        userRepository.save(nextHod);

        logAudit(actor.getUserId(), "DEPARTMENT_HOD_ASSIGNED", "DEPARTMENT",
                String.valueOf(departmentId),
                "Assigned HOD " + nextHod.getFullName() + " (#" + nextHodId + ") to " + dept.getDepartmentCode()
                        + (previousHodId != null ? " (previous HOD #" + previousHodId + ")" : ""));

        return getDepartment(actor, departmentId);
    }

    @Transactional
    public Map<String, Object> deleteOrArchiveDepartment(
            UserPrincipal actor,
            Long departmentId,
            Long reassignToDepartmentId,
            String mode
    ) {
        rbacService.assertCanManageDepartments(actor);
        Department dept = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));

        List<User> assignedUsers = userRepository.findByDepartmentIdAndDeletedAtIsNullOrderByFullNameAsc(departmentId);
        long facultyCount = assignedUsers.stream()
                .filter(u -> RoleType.fromString(u.getRole()) == RoleType.FACULTY)
                .count();
        long activityCount = activityRepository.countByDepartmentId(departmentId);
        long historyCount = facultyHistoryRepository.countByDepartmentId(departmentId);

        if (facultyCount > 0 && reassignToDepartmentId == null) {
            throw new ConflictException(
                    "Department " + dept.getDepartmentCode() + " still has " + facultyCount
                            + " active faculty member(s) and " + activityCount
                            + " historical work-hour record(s). Select a target department to reassign active faculty before archiving.",
                    Map.of(
                            "requiresReassignment", true,
                            "facultyCount", facultyCount,
                            "activityCount", activityCount,
                            "departmentCode", dept.getDepartmentCode()
                    )
            );
        }

        if (reassignToDepartmentId != null) {
            if (reassignToDepartmentId.equals(departmentId)) {
                throw new BadRequestException("Cannot reassign faculty to the same department being removed");
            }
            Department targetDept = departmentRepository.findByDepartmentIdAndDeletedAtIsNull(reassignToDepartmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Target reassignment department not found"));
            if (!"ACTIVE".equalsIgnoreCase(targetDept.getStatus())) {
                throw new BadRequestException("Target reassignment department must be ACTIVE");
            }
            Instant now = Instant.now();
            for (User u : assignedUsers) {
                if (RoleType.fromString(u.getRole()) == RoleType.FACULTY) {
                    facultyHistoryRepository
                            .findFirstByUserIdAndAssignedToIsNullOrderByAssignedFromDesc(u.getUserId())
                            .ifPresent(h -> {
                                h.setAssignedTo(now);
                                facultyHistoryRepository.save(h);
                            });
                    FacultyDepartmentHistory nextHist = new FacultyDepartmentHistory();
                    nextHist.setUserId(u.getUserId());
                    nextHist.setDepartmentId(targetDept.getDepartmentId());
                    nextHist.setAssignedBy(actor.getUserId());
                    nextHist.setAssignedFrom(now);
                    nextHist.setTransferReason("Reassigned on archival of " + dept.getDepartmentCode());
                    facultyHistoryRepository.save(nextHist);

                    u.setDepartmentId(targetDept.getDepartmentId());
                    userRepository.save(u);
                } else if (RoleType.fromString(u.getRole()) == RoleType.HOD) {
                    u.setDepartmentId(null);
                    userRepository.save(u);
                }
            }
        }

        boolean hasHistory = activityCount > 0 || historyCount > 0 || dept.getHodUserId() != null;
        if (hasHistory && !"ARCHIVE".equalsIgnoreCase(mode) && reassignToDepartmentId == null) {
            throw new ConflictException(
                    "Department " + dept.getDepartmentCode() + " has " + activityCount
                            + " historical work-hour activity record(s). Confirm archival (mode=ARCHIVE) so historical reports remain intact.",
                    Map.of(
                            "requiresArchiveConfirmation", true,
                            "facultyCount", facultyCount,
                            "activityCount", activityCount,
                            "departmentCode", dept.getDepartmentCode()
                    )
            );
        }

        Instant now = Instant.now();
        closeActiveHodHistory(departmentId, now);
        if (dept.getHodUserId() != null) {
            userRepository.findById(dept.getHodUserId()).ifPresent(hod -> {
                if (departmentId.equals(hod.getDepartmentId())) {
                    hod.setDepartmentId(null);
                    userRepository.save(hod);
                }
            });
        }

        if (!hasHistory && facultyCount == 0 && !"ARCHIVE".equalsIgnoreCase(mode)) {
            departmentRepository.delete(dept);
            logAudit(actor.getUserId(), "DEPARTMENT_DELETED", "DEPARTMENT",
                    String.valueOf(departmentId), "Permanently deleted empty department " + dept.getDepartmentCode());
            return Map.of("action", "DELETED", "departmentId", departmentId, "reassignedFacultyCount", 0);
        }

        dept.setHodUserId(null);
        dept.setStatus("INACTIVE");
        dept.setDeletedAt(now);
        // Free up department_code cleanly on archived record if needed while preserving code visibility
        departmentRepository.save(dept);

        logAudit(actor.getUserId(), "DEPARTMENT_ARCHIVED", "DEPARTMENT",
                String.valueOf(departmentId),
                "Archived department " + dept.getDepartmentCode() + " (reassigned " + facultyCount + " faculty)");

        return Map.of(
                "action", "ARCHIVED",
                "departmentId", departmentId,
                "reassignedFacultyCount", facultyCount,
                "preservedActivityCount", activityCount
        );
    }

    private void closeActiveHodHistory(Long departmentId, Instant when) {
        hodHistoryRepository.findFirstByDepartmentIdAndAssignedToIsNullOrderByAssignedFromDesc(departmentId)
                .ifPresent(active -> {
                    active.setAssignedTo(when);
                    hodHistoryRepository.save(active);
                });
    }

    private DepartmentDto toDto(
            Department d,
            Map<Long, User> userById,
            List<User> allActiveUsers,
            List<Activity> allActivities,
            Map<Long, List<FacultyDepartmentHistory>> histByUser,
            Map<Long, Long> userCurrentDept
    ) {
        User hod = d.getHodUserId() != null ? userById.get(d.getHodUserId()) : null;
        long facultyCount = allActiveUsers.stream()
                .filter(u -> d.getDepartmentId().equals(u.getDepartmentId())
                        && RoleType.fromString(u.getRole()) == RoleType.FACULTY)
                .count();

        List<Activity> deptActivities = allActivities.stream()
                .filter(a -> d.getDepartmentId().equals(
                        workHourCalculator.resolveEffectiveDepartmentId(a, histByUser, userCurrentDept)))
                .toList();
        var metrics = workHourCalculator.calculate(deptActivities);

        return new DepartmentDto(
                d.getDepartmentId(),
                d.getDepartmentCode(),
                d.getDepartmentName(),
                d.getDescription(),
                d.getHodUserId(),
                hod != null ? hod.getFullName() : null,
                hod != null ? hod.getEmail() : null,
                facultyCount,
                metrics.totalActivities(),
                metrics.totalPlannedHours(),
                metrics.totalActualHours(),
                d.getStatus(),
                d.getCreatedAt(),
                d.getUpdatedAt()
        );
    }

    private String normalizeCode(String raw) {
        String clean = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (clean.isEmpty()) {
            throw new BadRequestException("Department code is required");
        }
        return clean;
    }

    private String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "ACTIVE";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(upper)) {
            throw new BadRequestException("Department status must be ACTIVE or INACTIVE");
        }
        return upper;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
