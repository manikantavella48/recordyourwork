package com.recordyourwork.report.service;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.mapper.ActivityMapper;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.category.repository.CategoryRepository;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.entity.FacultyDepartmentHistory;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.department.repository.FacultyDepartmentHistoryRepository;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.report.dto.ErpReportDtos.DepartmentWorkHourReportResponse;
import com.recordyourwork.report.dto.ErpReportDtos.DepartmentWorkSummaryRow;
import com.recordyourwork.report.dto.ErpReportDtos.FacultyWorkHourReportResponse;
import com.recordyourwork.report.dto.ErpReportDtos.FacultyWorkHourSummaryDto;
import com.recordyourwork.report.dto.ErpReportDtos.InstitutionReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse;
import com.recordyourwork.report.dto.ProductivityReportResponse.CategoryAllocationDto;
import com.recordyourwork.report.dto.ProductivityReportResponse.TrendPointDto;
import com.recordyourwork.report.dto.ReportPeriod;
import com.recordyourwork.report.service.WorkHourCalculator.WorkHourMetrics;
import com.recordyourwork.security.UserPrincipal;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.service.UserService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkHourReportService {

    private static final String[] PALETTE = {
            "#2563EB", "#10B981", "#8B5CF6", "#F59E0B", "#0EA5E9", "#EC4899", "#14B8A6", "#6366F1"
    };

    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final CategoryRepository categoryRepository;
    private final DepartmentRepository departmentRepository;
    private final FacultyDepartmentHistoryRepository facultyHistoryRepository;
    private final UserRepository userRepository;
    private final CalendarService calendarService;
    private final UserService userService;
    private final RbacService rbacService;
    private final WorkHourCalculator calculator;

    public WorkHourReportService(
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            CategoryRepository categoryRepository,
            DepartmentRepository departmentRepository,
            FacultyDepartmentHistoryRepository facultyHistoryRepository,
            UserRepository userRepository,
            CalendarService calendarService,
            UserService userService,
            RbacService rbacService,
            WorkHourCalculator calculator
    ) {
        this.activityRepository = activityRepository;
        this.activityMapper = activityMapper;
        this.categoryRepository = categoryRepository;
        this.departmentRepository = departmentRepository;
        this.facultyHistoryRepository = facultyHistoryRepository;
        this.userRepository = userRepository;
        this.calendarService = calendarService;
        this.userService = userService;
        this.rbacService = rbacService;
        this.calculator = calculator;
    }

    @Transactional(readOnly = true)
    public InstitutionReportResponse getInstitutionReport(
            UserPrincipal actor,
            ReportPeriod period,
            LocalDate anchorDate,
            LocalDate startDate,
            LocalDate endDate
    ) {
        rbacService.assertCanViewInstitutionReports(actor);
        ZoneId zone = userService.getUserZoneId(actor.getUserId());
        DateRange range = resolveRange(period, anchorDate, startDate, endDate, zone);

        List<Department> departments = departmentRepository.findByDeletedAtIsNullOrderByDepartmentCodeAsc();
        List<User> activeUsers = userRepository.findByDeletedAtIsNullOrderByUserIdAsc();
        Map<Long, User> userById = activeUsers.stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));
        Map<Long, Long> currentDeptByUser = activeUsers.stream()
                .filter(u -> u.getDepartmentId() != null)
                .collect(Collectors.toMap(User::getUserId, User::getDepartmentId, (a, b) -> a));

        List<Activity> activities = activityRepository.findAllActiveBetween(range.start(), range.end());
        Map<Long, List<FacultyDepartmentHistory>> histByUser = loadHistoryByUser();
        Map<Long, Category> categories = loadAllCategoriesMap();

        WorkHourMetrics overall = calculator.calculate(activities);

        List<DepartmentWorkSummaryRow> deptBreakdown = departments.stream()
                .map(dept -> {
                    List<Activity> deptActs = activities.stream()
                            .filter(a -> dept.getDepartmentId().equals(
                                    calculator.resolveEffectiveDepartmentId(a, histByUser, currentDeptByUser)))
                            .toList();
                    WorkHourMetrics dm = calculator.calculate(deptActs);
                    User hod = dept.getHodUserId() != null ? userById.get(dept.getHodUserId()) : null;
                    long facultyCount = activeUsers.stream()
                            .filter(u -> dept.getDepartmentId().equals(u.getDepartmentId())
                                    && RoleType.fromString(u.getRole()) == RoleType.FACULTY)
                            .count();
                    return new DepartmentWorkSummaryRow(
                            dept.getDepartmentId(),
                            dept.getDepartmentCode(),
                            dept.getDepartmentName(),
                            dept.getHodUserId(),
                            hod != null ? hod.getFullName() : null,
                            facultyCount,
                            dm.totalActivities(),
                            dm.totalPlannedHours(),
                            dm.totalActualHours(),
                            dm.completedHours(),
                            dm.pendingHours(),
                            dm.averageCompletionPercentage()
                    );
                })
                .toList();

        Map<Long, Department> deptMap = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(Department::getDepartmentId, d -> d, (a, b) -> a));

        List<FacultyWorkHourSummaryDto> facultySummaries = activeUsers.stream()
                .filter(u -> RoleType.fromString(u.getRole()) == RoleType.FACULTY
                        || RoleType.fromString(u.getRole()) == RoleType.HOD)
                .map(u -> {
                    List<Activity> userActs = activities.stream()
                            .filter(a -> u.getUserId().equals(a.getUserId()))
                            .toList();
                    return buildFacultySummaryRow(u, deptMap, userActs);
                })
                .sorted(Comparator.comparingDouble(FacultyWorkHourSummaryDto::actualHours).reversed()
                        .thenComparing(FacultyWorkHourSummaryDto::fullName))
                .toList();

        long hodCount = activeUsers.stream()
                .filter(u -> RoleType.fromString(u.getRole()) == RoleType.HOD)
                .count();
        long facultyCount = activeUsers.stream()
                .filter(u -> RoleType.fromString(u.getRole()) == RoleType.FACULTY)
                .count();
        long activeDeptCount = departments.stream()
                .filter(d -> "ACTIVE".equalsIgnoreCase(d.getStatus()))
                .count();

        return new InstitutionReportResponse(
                period,
                range.label(),
                range.start(),
                range.end(),
                departments.size(),
                activeDeptCount,
                hodCount,
                facultyCount,
                overall.totalActivities(),
                overall.completedCount(),
                overall.partiallyCompletedCount(),
                overall.pendingCount(),
                overall.skippedCount(),
                overall.totalPlannedHours(),
                overall.totalActualHours(),
                overall.completedHours(),
                overall.partiallyCompletedHours(),
                overall.pendingHours(),
                overall.skippedHours(),
                overall.averageCompletionPercentage(),
                deptBreakdown,
                facultySummaries,
                buildCategoryBreakdown(activities, categories),
                buildTrends(period, range, activities)
        );
    }

    @Transactional(readOnly = true)
    public DepartmentWorkHourReportResponse getDepartmentReport(
            UserPrincipal actor,
            Long departmentId,
            ReportPeriod period,
            LocalDate anchorDate,
            LocalDate startDate,
            LocalDate endDate
    ) {
        rbacService.assertCanViewDepartment(actor, departmentId);
        Department dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        ZoneId zone = userService.getUserZoneId(actor.getUserId());
        LocalDate today = calendarService.todayInZone(zone);
        DateRange range = resolveRange(period, anchorDate, startDate, endDate, zone);

        List<User> allUsers = userRepository.findAll();
        Map<Long, User> userById = allUsers.stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));
        Map<Long, Long> currentDeptByUser = allUsers.stream()
                .filter(u -> u.getDeletedAt() == null && u.getDepartmentId() != null)
                .collect(Collectors.toMap(User::getUserId, User::getDepartmentId, (a, b) -> a));
        Map<Long, List<FacultyDepartmentHistory>> histByUser = loadHistoryByUser();
        Map<Long, Category> categories = loadAllCategoriesMap();

        List<Activity> rangeActivities = activityRepository.findAllActiveBetween(range.start(), range.end()).stream()
                .filter(a -> departmentId.equals(calculator.resolveEffectiveDepartmentId(a, histByUser, currentDeptByUser)))
                .toList();

        WorkHourMetrics metrics = calculator.calculate(rangeActivities);

        // Today, weekly, monthly department summaries
        LocalDate monthStart = YearMonth.from(today).atDay(1);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate minRolling = monthStart.isBefore(weekStart) ? monthStart : weekStart;
        List<Activity> rollingActs = activityRepository.findAllActiveBetween(minRolling, today).stream()
                .filter(a -> departmentId.equals(calculator.resolveEffectiveDepartmentId(a, histByUser, currentDeptByUser)))
                .toList();

        WorkHourMetrics todayM = calculator.calculate(rollingActs.stream()
                .filter(a -> a.getActivityDate().equals(today)).toList());
        WorkHourMetrics weekM = calculator.calculate(rollingActs.stream()
                .filter(a -> !a.getActivityDate().isBefore(weekStart) && !a.getActivityDate().isAfter(today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))))
                .toList());
        WorkHourMetrics monthM = calculator.calculate(rollingActs.stream()
                .filter(a -> !a.getActivityDate().isBefore(monthStart)).toList());

        List<User> deptMembers = allUsers.stream()
                .filter(u -> u.getDeletedAt() == null && departmentId.equals(u.getDepartmentId())
                        && RoleType.fromString(u.getRole()) == RoleType.FACULTY)
                .toList();

        // Include historical contributors who logged activities under this dept during the period
        Set<Long> memberIds = new LinkedHashSet<>();
        deptMembers.forEach(u -> memberIds.add(u.getUserId()));
        rangeActivities.forEach(a -> memberIds.add(a.getUserId()));

        Map<Long, Department> deptMap = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(Department::getDepartmentId, d -> d, (a, b) -> a));

        List<FacultyWorkHourSummaryDto> facultyRows = memberIds.stream()
                .map(userById::get)
                .filter(u -> u != null && (RoleType.fromString(u.getRole()) == RoleType.FACULTY
                        || RoleType.fromString(u.getRole()) == RoleType.HOD))
                .map(u -> {
                    List<Activity> userDeptActs = rangeActivities.stream()
                            .filter(a -> u.getUserId().equals(a.getUserId()))
                            .toList();
                    return buildFacultySummaryRow(u, deptMap, userDeptActs);
                })
                .sorted(Comparator.comparingDouble(FacultyWorkHourSummaryDto::actualHours).reversed()
                        .thenComparing(FacultyWorkHourSummaryDto::fullName))
                .toList();

        User hod = dept.getHodUserId() != null ? userById.get(dept.getHodUserId()) : null;
        return new DepartmentWorkHourReportResponse(
                dept.getDepartmentId(),
                dept.getDepartmentCode(),
                dept.getDepartmentName(),
                dept.getHodUserId(),
                hod != null ? hod.getFullName() : null,
                deptMembers.size(),
                period,
                range.label(),
                range.start(),
                range.end(),
                todayM.totalPlannedHours(),
                todayM.totalActualHours(),
                weekM.totalPlannedHours(),
                weekM.totalActualHours(),
                monthM.totalPlannedHours(),
                monthM.totalActualHours(),
                metrics.totalActivities(),
                metrics.completedCount(),
                metrics.partiallyCompletedCount(),
                metrics.pendingCount(),
                metrics.skippedCount(),
                metrics.totalPlannedHours(),
                metrics.totalActualHours(),
                metrics.completedHours(),
                metrics.partiallyCompletedHours(),
                metrics.pendingHours(),
                metrics.skippedHours(),
                metrics.averageCompletionPercentage(),
                facultyRows,
                buildCategoryBreakdown(rangeActivities, categories),
                buildTrends(period, range, rangeActivities)
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<FacultyWorkHourSummaryDto> getDepartmentFacultySummary(
            UserPrincipal actor,
            Long departmentId,
            ReportPeriod period,
            LocalDate anchorDate,
            LocalDate startDate,
            LocalDate endDate,
            String query,
            int page,
            int size
    ) {
        DepartmentWorkHourReportResponse report = getDepartmentReport(
                actor, departmentId, period, anchorDate, startDate, endDate);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<FacultyWorkHourSummaryDto> filtered = report.facultyBreakdown().stream()
                .filter(f -> q.isEmpty()
                        || (f.fullName() != null && f.fullName().toLowerCase(Locale.ROOT).contains(q))
                        || (f.email() != null && f.email().toLowerCase(Locale.ROOT).contains(q))
                        || (f.employeeId() != null && f.employeeId().toLowerCase(Locale.ROOT).contains(q)))
                .toList();

        int safePage = Math.max(0, page);
        int safeSize = Math.min(200, Math.max(1, size));
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return PagedResponse.from(new PageImpl<>(filtered.subList(from, to), PageRequest.of(safePage, safeSize), filtered.size()));
    }

    @Transactional(readOnly = true)
    public FacultyWorkHourReportResponse getFacultyReport(
            UserPrincipal actor,
            Long facultyUserId,
            ReportPeriod period,
            LocalDate anchorDate,
            LocalDate startDate,
            LocalDate endDate
    ) {
        User target = userRepository.findById(facultyUserId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        rbacService.assertCanViewFacultyReport(actor, target);

        ZoneId zone = userService.getUserZoneId(facultyUserId);
        LocalDate today = calendarService.todayInZone(zone);
        DateRange range = resolveRange(period, anchorDate, startDate, endDate, zone);

        List<Activity> rangeActivities = activityRepository.findActiveByUserAndDateBetween(
                facultyUserId, range.start(), range.end());
        WorkHourMetrics metrics = calculator.calculate(rangeActivities);

        LocalDate monthStart = YearMonth.from(today).atDay(1);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate minRolling = monthStart.isBefore(weekStart) ? monthStart : weekStart;
        List<Activity> rollingActs = activityRepository.findActiveByUserAndDateBetween(
                facultyUserId, minRolling, today);

        WorkHourMetrics todayM = calculator.calculate(rollingActs.stream()
                .filter(a -> a.getActivityDate().equals(today)).toList());
        WorkHourMetrics weekM = calculator.calculate(rollingActs.stream()
                .filter(a -> !a.getActivityDate().isBefore(weekStart)).toList());
        WorkHourMetrics monthM = calculator.calculate(rollingActs.stream()
                .filter(a -> !a.getActivityDate().isBefore(monthStart)).toList());

        Department dept = target.getDepartmentId() != null
                ? departmentRepository.findById(target.getDepartmentId()).orElse(null)
                : null;
        Map<Long, Category> categories = activityMapper.preloadCategories(facultyUserId);
        List<ActivityResponse> activityDtos = rangeActivities.stream()
                .sorted(Comparator.comparing(Activity::getActivityDate).reversed()
                        .thenComparing(Activity::getStartTime))
                .map(a -> activityMapper.toResponse(a, categories))
                .toList();

        return new FacultyWorkHourReportResponse(
                target.getUserId(),
                target.getEmployeeId(),
                target.getFullName(),
                target.getEmail(),
                RoleType.normalizeName(target.getRole()),
                target.getDesignation(),
                target.getDepartmentId(),
                dept != null ? dept.getDepartmentCode() : null,
                dept != null ? dept.getDepartmentName() : null,
                period,
                range.label(),
                range.start(),
                range.end(),
                todayM.totalPlannedHours(),
                todayM.totalActualHours(),
                weekM.totalPlannedHours(),
                weekM.totalActualHours(),
                monthM.totalPlannedHours(),
                monthM.totalActualHours(),
                metrics.totalActivities(),
                metrics.completedCount(),
                metrics.partiallyCompletedCount(),
                metrics.pendingCount(),
                metrics.skippedCount(),
                metrics.totalPlannedHours(),
                metrics.totalActualHours(),
                metrics.completedHours(),
                metrics.partiallyCompletedHours(),
                metrics.pendingHours(),
                metrics.skippedHours(),
                metrics.averageCompletionPercentage(),
                buildCategoryBreakdown(rangeActivities, categories),
                buildTrends(period, range, rangeActivities),
                activityDtos
        );
    }

    public ProductivityReportResponse toExportableReport(InstitutionReportResponse r) {
        List<CategoryAllocationDto> deptRowsAsCats = r.departmentBreakdown().stream()
                .map(d -> new CategoryAllocationDto(
                        d.departmentCode() + " - " + d.departmentName(),
                        "#2563EB",
                        d.activityCount(),
                        d.plannedHours(),
                        d.completedHours(),
                        d.actualHours(),
                        d.completionPercentage()
                ))
                .toList();
        return new ProductivityReportResponse(
                r.period(),
                "Institution: " + r.periodLabel(),
                "Asia/Kolkata",
                r.startDate(),
                r.endDate(),
                r.totalActivities(),
                r.completedCount(),
                r.partiallyCompletedCount(),
                r.pendingCount(),
                r.skippedCount(),
                r.totalPlannedHours(),
                r.completedHours(),
                r.partiallyCompletedHours(),
                r.pendingHours(),
                r.skippedHours(),
                r.totalActualHours(),
                r.overallCompletionPercentage(),
                deptRowsAsCats.isEmpty() ? r.categoryBreakdown() : deptRowsAsCats,
                r.trendPoints(),
                null
        );
    }

    public ProductivityReportResponse toExportableReport(DepartmentWorkHourReportResponse r) {
        List<CategoryAllocationDto> facultyRows = r.facultyBreakdown().stream()
                .map(f -> new CategoryAllocationDto(
                        f.fullName() + (f.employeeId() != null ? " (" + f.employeeId() + ")" : ""),
                        "#4F46E5",
                        f.activityCount(),
                        f.plannedHours(),
                        f.completedHours(),
                        f.actualHours(),
                        f.completionPercentage()
                ))
                .toList();
        return new ProductivityReportResponse(
                r.period(),
                r.departmentCode() + " - " + r.departmentName() + " (" + r.periodLabel() + ")",
                "Asia/Kolkata",
                r.startDate(),
                r.endDate(),
                r.totalActivities(),
                r.completedCount(),
                r.partiallyCompletedCount(),
                r.pendingCount(),
                r.skippedCount(),
                r.totalPlannedHours(),
                r.completedHours(),
                r.partiallyCompletedHours(),
                r.pendingHours(),
                r.skippedHours(),
                r.totalActualHours(),
                r.overallCompletionPercentage(),
                facultyRows.isEmpty() ? r.categoryBreakdown() : facultyRows,
                r.trendPoints(),
                null
        );
    }

    public ProductivityReportResponse toExportableReport(FacultyWorkHourReportResponse r) {
        return new ProductivityReportResponse(
                r.period(),
                r.fullName() + (r.departmentCode() != null ? " [" + r.departmentCode() + "]" : "") + " (" + r.periodLabel() + ")",
                "Asia/Kolkata",
                r.startDate(),
                r.endDate(),
                r.totalActivities(),
                r.completedCount(),
                r.partiallyCompletedCount(),
                r.pendingCount(),
                r.skippedCount(),
                r.totalPlannedHours(),
                r.completedHours(),
                r.partiallyCompletedHours(),
                r.pendingHours(),
                r.skippedHours(),
                r.totalActualHours(),
                r.overallCompletionPercentage(),
                r.categoryBreakdown(),
                r.trendPoints(),
                null
        );
    }

    private FacultyWorkHourSummaryDto buildFacultySummaryRow(
            User u, Map<Long, Department> deptMap, List<Activity> activities) {
        WorkHourMetrics m = calculator.calculate(activities);
        Department d = u.getDepartmentId() != null ? deptMap.get(u.getDepartmentId()) : null;
        return new FacultyWorkHourSummaryDto(
                u.getUserId(),
                u.getEmployeeId(),
                u.getFullName(),
                u.getEmail(),
                RoleType.normalizeName(u.getRole()),
                u.getDesignation(),
                u.getDepartmentId(),
                d != null ? d.getDepartmentCode() : null,
                d != null ? d.getDepartmentName() : null,
                u.getStatus(),
                m.totalActivities(),
                m.completedCount(),
                m.partiallyCompletedCount(),
                m.pendingCount(),
                m.skippedCount(),
                m.totalPlannedHours(),
                m.totalActualHours(),
                m.completedHours(),
                m.pendingHours(),
                m.averageCompletionPercentage()
        );
    }

    private List<CategoryAllocationDto> buildCategoryBreakdown(
            List<Activity> activities, Map<Long, Category> categories) {
        Map<String, List<Activity>> grouped = new LinkedHashMap<>();
        Map<String, String> colors = new LinkedHashMap<>();
        int idx = 0;

        for (Activity a : activities) {
            Category cat = a.getCategoryId() != null ? categories.get(a.getCategoryId()) : null;
            String name = cat != null ? cat.getCategoryName() : "Uncategorized";
            String color = cat != null ? cat.getColorCode() : PALETTE[idx % PALETTE.length];
            grouped.computeIfAbsent(name, k -> new ArrayList<>()).add(a);
            colors.putIfAbsent(name, color);
            idx++;
        }

        return grouped.entrySet().stream()
                .map(entry -> {
                    WorkHourMetrics m = calculator.calculate(entry.getValue());
                    return new CategoryAllocationDto(
                            entry.getKey(),
                            colors.get(entry.getKey()),
                            m.totalActivities(),
                            m.totalPlannedHours(),
                            m.completedHours(),
                            m.totalActualHours(),
                            m.averageCompletionPercentage()
                    );
                })
                .sorted(Comparator.comparingDouble(CategoryAllocationDto::plannedHours).reversed())
                .toList();
    }

    private List<TrendPointDto> buildTrends(ReportPeriod period, DateRange range, List<Activity> activities) {
        List<TrendPointDto> points = new ArrayList<>();
        long daysBetween = java.time.temporal.ChronoUnit.DAYS.between(range.start(), range.end()) + 1;
        if (daysBetween <= 45 && (period == ReportPeriod.DAILY || period == ReportPeriod.WEEKLY || period == ReportPeriod.MONTHLY)) {
            Map<LocalDate, List<Activity>> byDate = activities.stream()
                    .collect(Collectors.groupingBy(Activity::getActivityDate));
            for (LocalDate d = range.start(); !d.isAfter(range.end()); d = d.plusDays(1)) {
                WorkHourMetrics m = calculator.calculate(byDate.getOrDefault(d, List.of()));
                String label = period == ReportPeriod.WEEKLY
                        ? d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth()
                        : d.toString();
                points.add(new TrendPointDto(
                        label, d, d, m.totalPlannedHours(), m.completedHours(),
                        m.totalActualHours(), m.averageCompletionPercentage()));
            }
        } else {
            YearMonth startYm = YearMonth.from(range.start());
            YearMonth endYm = YearMonth.from(range.end());
            Map<YearMonth, List<Activity>> byYm = activities.stream()
                    .collect(Collectors.groupingBy(a -> YearMonth.from(a.getActivityDate())));
            for (YearMonth ym = startYm; !ym.isAfter(endYm); ym = ym.plusMonths(1)) {
                WorkHourMetrics m = calculator.calculate(byYm.getOrDefault(ym, List.of()));
                points.add(new TrendPointDto(
                        ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear(),
                        ym.atDay(1),
                        ym.atEndOfMonth(),
                        m.totalPlannedHours(),
                        m.completedHours(),
                        m.totalActualHours(),
                        m.averageCompletionPercentage()
                ));
            }
        }
        return points;
    }

    private Map<Long, List<FacultyDepartmentHistory>> loadHistoryByUser() {
        return facultyHistoryRepository.findAll().stream()
                .collect(Collectors.groupingBy(FacultyDepartmentHistory::getUserId));
    }

    private Map<Long, Category> loadAllCategoriesMap() {
        return categoryRepository.findAll().stream()
                .collect(Collectors.toMap(Category::getCategoryId, c -> c, (a, b) -> a));
    }

    private DateRange resolveRange(
            ReportPeriod period, LocalDate anchorDate, LocalDate startDate, LocalDate endDate, ZoneId zone) {
        if (startDate != null && endDate != null) {
            if (endDate.isBefore(startDate)) {
                throw new BadRequestException("End date cannot be before start date");
            }
            return new DateRange(startDate, endDate, startDate + " to " + endDate);
        }
        LocalDate anchor = anchorDate != null ? anchorDate : calendarService.todayInZone(zone);
        return switch (period) {
            case DAILY -> new DateRange(anchor, anchor, anchor.toString());
            case WEEKLY -> {
                LocalDate start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new DateRange(start, start.plusDays(6), "Week of " + start);
            }
            case MONTHLY -> {
                YearMonth ym = YearMonth.from(anchor);
                yield new DateRange(
                        ym.atDay(1),
                        ym.atEndOfMonth(),
                        ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear()
                );
            }
            case QUARTERLY -> {
                int q = (anchor.getMonthValue() - 1) / 3 + 1;
                int startMonth = (q - 1) * 3 + 1;
                LocalDate start = LocalDate.of(anchor.getYear(), startMonth, 1);
                LocalDate end = start.plusMonths(2).with(TemporalAdjusters.lastDayOfMonth());
                yield new DateRange(start, end, "Q" + q + " " + anchor.getYear());
            }
            case HALF_YEARLY -> {
                int h = anchor.getMonthValue() <= 6 ? 1 : 2;
                int startMonth = h == 1 ? 1 : 7;
                LocalDate start = LocalDate.of(anchor.getYear(), startMonth, 1);
                LocalDate end = start.plusMonths(5).with(TemporalAdjusters.lastDayOfMonth());
                yield new DateRange(start, end, "H" + h + " " + anchor.getYear());
            }
            case YEARLY -> {
                LocalDate start = LocalDate.of(anchor.getYear(), Month.JANUARY, 1);
                LocalDate end = LocalDate.of(anchor.getYear(), Month.DECEMBER, 31);
                yield new DateRange(start, end, String.valueOf(anchor.getYear()));
            }
        };
    }

    private record DateRange(LocalDate start, LocalDate end, String label) {
    }
}
