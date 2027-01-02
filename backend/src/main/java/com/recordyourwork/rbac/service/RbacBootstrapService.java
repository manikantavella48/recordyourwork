package com.recordyourwork.rbac.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.entity.Priority;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.entity.DepartmentHodHistory;
import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import com.recordyourwork.department.repository.DepartmentHodHistoryRepository;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.department.repository.FacultyDepartmentHistoryRepository;
import com.recordyourwork.rbac.entity.PermissionEntity;
import com.recordyourwork.rbac.entity.RoleEntity;
import com.recordyourwork.rbac.entity.RolePermissionEntity;
import com.recordyourwork.rbac.model.PermissionKey;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.rbac.repository.PermissionRepository;
import com.recordyourwork.rbac.repository.RolePermissionRepository;
import com.recordyourwork.rbac.repository.RoleRepository;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.entity.UserSettings;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.repository.UserSettingsRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RbacBootstrapService implements ApplicationRunner {

    private static final String[][] DEFAULT_DEPARTMENTS = {
            {"CSE", "Computer Science & Engineering", "Core computing, systems, and software engineering"},
            {"CSE-AIML", "CSE (AI & ML)", "Artificial Intelligence and Machine Learning specialization"},
            {"CSE-DS", "CSE (Data Science)", "Data Science, Analytics, and Big Data"},
            {"DE", "Data Engineering", "Data Pipelines, Warehousing, and Distributed Storage"},
            {"ECE", "Electronics & Communication Engineering", "Embedded systems, VLSI, and communications"},
            {"EEE", "Electrical & Electronics Engineering", "Power systems, control, and instrumentation"},
            {"MECH", "Mechanical Engineering", "Design, thermal, and manufacturing engineering"},
            {"CIVIL", "Civil Engineering", "Structural, geotechnical, and infrastructure engineering"}
    };

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final DepartmentRepository departmentRepository;
    private final DepartmentHodHistoryRepository hodHistoryRepository;
    private final FacultyDepartmentHistoryRepository facultyHistoryRepository;
    private final UserRepository userRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final ActivityRepository activityRepository;
    private final PasswordEncoder passwordEncoder;
    private final RbacService rbacService;

    private final boolean seedDefaultDepartments;
    private final boolean seedDemoAccounts;
    private final String bootstrapAdminEmail;
    private final String bootstrapAdminPassword;

    public RbacBootstrapService(
            RoleRepository roleRepository,
            PermissionRepository permissionRepository,
            RolePermissionRepository rolePermissionRepository,
            DepartmentRepository departmentRepository,
            DepartmentHodHistoryRepository hodHistoryRepository,
            FacultyDepartmentHistoryRepository facultyHistoryRepository,
            UserRepository userRepository,
            UserSettingsRepository userSettingsRepository,
            ActivityRepository activityRepository,
            PasswordEncoder passwordEncoder,
            RbacService rbacService,
            @Value("${app.seed.default-departments:true}") boolean seedDefaultDepartments,
            @Value("${app.seed.demo-accounts:false}") boolean seedDemoAccounts,
            @Value("${app.seed.bootstrap-admin-email:}") String bootstrapAdminEmail,
            @Value("${app.seed.bootstrap-admin-password:}") String bootstrapAdminPassword
    ) {
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.departmentRepository = departmentRepository;
        this.hodHistoryRepository = hodHistoryRepository;
        this.facultyHistoryRepository = facultyHistoryRepository;
        this.userRepository = userRepository;
        this.userSettingsRepository = userSettingsRepository;
        this.activityRepository = activityRepository;
        this.passwordEncoder = passwordEncoder;
        this.rbacService = rbacService;
        this.seedDefaultDepartments = seedDefaultDepartments;
        this.seedDemoAccounts = seedDemoAccounts;
        this.bootstrapAdminEmail = bootstrapAdminEmail;
        this.bootstrapAdminPassword = bootstrapAdminPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedRolesAndPermissions();

        if (seedDefaultDepartments && departmentRepository.count() == 0) {
            for (String[] row : DEFAULT_DEPARTMENTS) {
                Department dept = new Department();
                dept.setDepartmentCode(row[0]);
                dept.setDepartmentName(row[1]);
                dept.setDescription(row[2]);
                dept.setStatus("ACTIVE");
                departmentRepository.save(dept);
            }
        }

        if (bootstrapAdminEmail != null && !bootstrapAdminEmail.isBlank()
                && bootstrapAdminPassword != null && !bootstrapAdminPassword.isBlank()
                && !userRepository.existsByEmailIgnoreCase(bootstrapAdminEmail.trim())) {
            createAccount("EMP-ADMIN-00", "System Administrator", bootstrapAdminEmail.trim(),
                    bootstrapAdminPassword, "ADMIN", null, "System Administrator", LocalDate.now());
        }

        if (seedDemoAccounts) {
            seedDemoEnvironment();
        }
    }

    private void seedRolesAndPermissions() {
        Map<RoleType, RoleEntity> roles = new EnumMap<>(RoleType.class);
        for (RoleType rt : RoleType.values()) {
            RoleEntity entity = roleRepository.findByRoleNameIgnoreCase(rt.name()).orElseGet(() -> {
                RoleEntity created = new RoleEntity();
                created.setRoleName(rt.name());
                created.setDescription(rt.name() + " system role");
                return roleRepository.save(created);
            });
            roles.put(rt, entity);
        }

        Map<PermissionKey, PermissionEntity> perms = new EnumMap<>(PermissionKey.class);
        for (PermissionKey pk : PermissionKey.values()) {
            PermissionEntity entity = permissionRepository.findByPermissionKey(pk.name()).orElseGet(() -> {
                PermissionEntity created = new PermissionEntity();
                created.setPermissionKey(pk.name());
                created.setDescription(pk.getDescription());
                return permissionRepository.save(created);
            });
            perms.put(pk, entity);
        }

        for (RoleType rt : RoleType.values()) {
            RoleEntity roleEntity = roles.get(rt);
            for (PermissionKey pk : rbacService.getPermissionsForRole(rt)) {
                PermissionEntity permEntity = perms.get(pk);
                if (!rolePermissionRepository.existsByRoleIdAndPermissionId(
                        roleEntity.getRoleId(), permEntity.getPermissionId())) {
                    RolePermissionEntity rp = new RolePermissionEntity();
                    rp.setRoleId(roleEntity.getRoleId());
                    rp.setPermissionId(permEntity.getPermissionId());
                    rolePermissionRepository.save(rp);
                }
            }
        }
    }

    private void seedDemoEnvironment() {
        Department cse = departmentRepository.findByDepartmentCodeIgnoreCase("CSE").orElse(null);
        Department de = departmentRepository.findByDepartmentCodeIgnoreCase("DE").orElse(null);
        if (cse == null || de == null) {
            return;
        }

        User admin = ensureDemoUser("EMP-ADM-001", "Dr. System Admin", "admin@recordyourwork.edu",
                "ADMIN", null, "System Administrator");
        ensureDemoUser("EMP-PRN-001", "Dr. A. Principal", "principal@recordyourwork.edu",
                "PRINCIPAL", null, "Principal");

        User hodCse = ensureDemoUser("EMP-HOD-CSE", "Dr. K. Sharma", "hod.cse@recordyourwork.edu",
                "HOD", cse.getDepartmentId(), "Professor & Head (CSE)");
        User hodDe = ensureDemoUser("EMP-HOD-DE", "Dr. R. Nair", "hod.de@recordyourwork.edu",
                "HOD", de.getDepartmentId(), "Professor & Head (DE)");

        assignHodIfEmpty(cse, hodCse, admin.getUserId());
        assignHodIfEmpty(de, hodDe, admin.getUserId());

        User facCse = ensureDemoUser("EMP-FAC-CSE1", "Prof. Priya Rao", "faculty.cse@recordyourwork.edu",
                "FACULTY", cse.getDepartmentId(), "Assistant Professor");
        User facDe = ensureDemoUser("EMP-FAC-DE1", "Prof. Arjun Verma", "faculty.de@recordyourwork.edu",
                "FACULTY", de.getDepartmentId(), "Associate Professor");

        ensureFacultyHistory(facCse, cse.getDepartmentId(), admin.getUserId());
        ensureFacultyHistory(facDe, de.getDepartmentId(), admin.getUserId());

        if (activityRepository.count() == 0) {
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
            seedSampleActivity(facCse, cse.getDepartmentId(), today, "09:00", "11:00",
                    "Data Structures Lecture (CSE-A)", ActivityStatus.COMPLETED, 100);
            seedSampleActivity(facCse, cse.getDepartmentId(), today, "14:00", "15:30",
                    "Lab Evaluation & Mentoring", ActivityStatus.PARTIALLY_COMPLETED, 60);
            seedSampleActivity(facDe, de.getDepartmentId(), today, "10:00", "12:00",
                    "Distributed Data Pipelines Seminar", ActivityStatus.COMPLETED, 100);
            seedSampleActivity(hodCse, cse.getDepartmentId(), today, "11:00", "12:00",
                    "Department Academic Review", ActivityStatus.COMPLETED, 100);
        }
    }

    private User ensureDemoUser(
            String employeeId, String fullName, String email, String role, Long departmentId, String designation) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() ->
                createAccount(employeeId, fullName, email, "FacultyPass1!", role, departmentId,
                        designation, LocalDate.of(2024, 6, 1)));
    }

    private User createAccount(
            String employeeId, String fullName, String email, String rawPassword,
            String role, Long departmentId, String designation, LocalDate doj) {
        User u = new User();
        u.setEmployeeId(employeeId);
        u.setFullName(fullName);
        u.setEmail(email.toLowerCase());
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setRole(role);
        u.setDepartmentId(departmentId);
        u.setDesignation(designation);
        u.setDateOfJoining(doj);
        u.setStatus("ACTIVE");
        u.setEmailVerified(true);
        u = userRepository.save(u);

        UserSettings settings = new UserSettings();
        settings.setUserId(u.getUserId());
        settings.setTimezone("Asia/Kolkata");
        userSettingsRepository.save(settings);
        return u;
    }

    private void assignHodIfEmpty(Department dept, User hod, Long actorId) {
        if (dept.getHodUserId() == null) {
            dept.setHodUserId(hod.getUserId());
            departmentRepository.save(dept);
            DepartmentHodHistory hist = new DepartmentHodHistory();
            hist.setDepartmentId(dept.getDepartmentId());
            hist.setHodUserId(hod.getUserId());
            hist.setAssignedBy(actorId);
            hist.setAssignedFrom(Instant.now());
            hist.setRemarks("Initial HOD assignment");
            hodHistoryRepository.save(hist);
        }
    }

    private void ensureFacultyHistory(User faculty, Long deptId, Long actorId) {
        if (facultyHistoryRepository.findFirstByUserIdAndAssignedToIsNullOrderByAssignedFromDesc(faculty.getUserId())
                .isEmpty()) {
            FacultyDepartmentHistory hist = new FacultyDepartmentHistory();
            hist.setUserId(faculty.getUserId());
            hist.setDepartmentId(deptId);
            hist.setAssignedBy(actorId);
            hist.setAssignedFrom(Instant.now());
            hist.setTransferReason("Initial department assignment");
            facultyHistoryRepository.save(hist);
        }
    }

    private void seedSampleActivity(
            User user, Long deptId, LocalDate date, String start, String end,
            String title, ActivityStatus status, int pct) {
        ZoneId zone = ZoneId.of("Asia/Kolkata");
        LocalTime st = LocalTime.parse(start);
        LocalTime et = LocalTime.parse(end);
        Instant stInst = date.atTime(st).atZone(zone).toInstant();
        Instant etInst = date.atTime(et).atZone(zone).toInstant();

        Activity a = new Activity();
        a.setActivityUuid(UUID.randomUUID().toString());
        a.setUserId(user.getUserId());
        a.setDepartmentId(deptId);
        a.setTitle(title);
        a.setActivityDate(date);
        a.setStartTime(st);
        a.setEndTime(et);
        a.setStartDatetime(stInst);
        a.setEndDatetime(etInst);
        a.setPriority(Priority.HIGH);
        a.setStatus(status);
        a.setCompletionPercentage(BigDecimal.valueOf(pct));
        if (status == ActivityStatus.COMPLETED) {
            a.setActualStart(stInst);
            a.setActualEnd(etInst);
            a.setActualDurationMinutes((int) java.time.Duration.between(st, et).toMinutes());
            a.setCompletedAt(etInst);
        } else if (status == ActivityStatus.PARTIALLY_COMPLETED) {
            int mins = (int) Math.round(java.time.Duration.between(st, et).toMinutes() * (pct / 100.0));
            a.setActualStart(stInst);
            a.setActualEnd(stInst.plusSeconds(mins * 60L));
            a.setActualDurationMinutes(mins);
        }
        a.setUpdatedBy(user.getUserId());
        activityRepository.save(a);
    }
}
