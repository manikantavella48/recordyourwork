package com.recordyourwork.activity.service;

import com.recordyourwork.activity.dto.ActivityRequest;
import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.activity.dto.ActivityStatusUpdateRequest;
import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.entity.Priority;
import com.recordyourwork.activity.mapper.ActivityMapper;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.activity.validation.ActivityValidator;
import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.category.service.CategoryService;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.planner.entity.DailyPlan;
import com.recordyourwork.planner.service.PlanAnchorService;
import com.recordyourwork.sync.entity.SyncLog;
import com.recordyourwork.sync.repository.SyncLogRepository;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.service.UserService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityService {

    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final ActivityValidator activityValidator;
    private final CalendarService calendarService;
    private final CategoryService categoryService;
    private final PlanAnchorService planAnchorService;
    private final SyncLogRepository syncLogRepository;
    private final UserService userService;
    private final UserRepository userRepository;

    public ActivityService(
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            ActivityValidator activityValidator,
            CalendarService calendarService,
            CategoryService categoryService,
            PlanAnchorService planAnchorService,
            SyncLogRepository syncLogRepository,
            UserService userService,
            UserRepository userRepository
    ) {
        this.activityRepository = activityRepository;
        this.activityMapper = activityMapper;
        this.activityValidator = activityValidator;
        this.calendarService = calendarService;
        this.categoryService = categoryService;
        this.planAnchorService = planAnchorService;
        this.syncLogRepository = syncLogRepository;
        this.userService = userService;
        this.userRepository = userRepository;
    }

    @Transactional
    public ActivityResponse createActivity(Long userId, ActivityRequest request, String headerIdempotencyKey) {
        String opKey = resolveIdempotencyKey(headerIdempotencyKey, request.clientOperationId());
        if (opKey != null) {
            Optional<SyncLog> existingLog = syncLogRepository.findByUserIdAndClientOperationId(userId, opKey);
            if (existingLog.isPresent()) {
                Optional<Activity> existing = activityRepository.findByActivityUuidAndUserId(
                        existingLog.get().getRecordUuid(), userId);
                if (existing.isPresent() && existing.get().getDeletedAt() == null) {
                    return activityMapper.toResponse(existing.get(), activityMapper.preloadCategories(userId));
                }
            }
        }

        if (request.activityUuid() != null && !request.activityUuid().isBlank()) {
            Optional<Activity> existingByUuid = activityRepository.findByActivityUuidAndUserId(
                    request.activityUuid().trim(), userId);
            if (existingByUuid.isPresent()) {
                Activity found = existingByUuid.get();
                if (found.getDeletedAt() != null) {
                    throw new ConflictException("Activity UUID was previously deleted");
                }
                return activityMapper.toResponse(found, activityMapper.preloadCategories(userId));
            }
        }

        activityValidator.validateTimeRange(request.startTime(), request.endTime());
        DailyPlan plan = planAnchorService.getOrCreateAndLockPlan(userId, request.activityDate());
        assertNoOverlap(userId, request.activityDate(), request.startTime(), request.endTime(), null);

        Category category = categoryService.resolveAccessibleCategory(request.categoryId(), userId);
        ZoneId userZone = userService.getUserZoneId(userId);

        Activity activity = new Activity();
        activity.setActivityUuid(
                request.activityUuid() != null && !request.activityUuid().isBlank()
                        ? request.activityUuid().trim()
                        : UUID.randomUUID().toString()
        );
        activity.setUserId(userId);
        activity.setDepartmentId(userRepository.findById(userId).map(User::getDepartmentId).orElse(null));
        activity.setPlanId(plan.getPlanId());
        activity.setCategoryId(category != null ? category.getCategoryId() : null);
        activity.setTitle(request.title().trim());
        activity.setDescription(trimToNull(request.description()));
        activity.setActivityDate(request.activityDate());
        activity.setStartTime(request.startTime());
        activity.setEndTime(request.endTime());
        activity.setStartDatetime(calendarService.toUtcInstant(request.activityDate(), request.startTime(), userZone));
        activity.setEndDatetime(calendarService.toUtcInstant(request.activityDate(), request.endTime(), userZone));
        activity.setPriority(request.priority() != null ? request.priority() : Priority.MEDIUM);
        activity.setRemarks(trimToNull(request.remarks()));
        activity.setUpdatedBy(userId);

        ActivityStatus status = request.status() != null ? request.status() : ActivityStatus.NOT_STARTED;
        applyStatusAndActuals(activity, status, request.completionPercentage(),
                request.actualStart(), request.actualEnd());

        activity = activityRepository.saveAndFlush(activity);

        if (opKey != null) {
            SyncLog logEntry = new SyncLog();
            logEntry.setUserId(userId);
            logEntry.setClientOperationId(opKey);
            logEntry.setRecordUuid(activity.getActivityUuid());
            logEntry.setEntityType("ACTIVITY");
            logEntry.setOperation("CREATE");
            logEntry.setSyncStatus("SYNCED");
            logEntry.setServerVersion(activity.getVersion());
            syncLogRepository.save(logEntry);
        }

        return activityMapper.toResponse(activity, activityMapper.preloadCategories(userId));
    }

    @Transactional(readOnly = true)
    public List<ActivityResponse> listByDate(Long userId, LocalDate date) {
        Map<Long, Category> categories = activityMapper.preloadCategories(userId);
        return activityRepository.findActiveByUserAndDate(userId, date).stream()
                .map(a -> activityMapper.toResponse(a, categories))
                .toList();
    }

    @Transactional(readOnly = true)
    public ActivityResponse getById(Long userId, Long activityId) {
        Activity activity = requireOwnedActivity(userId, activityId);
        return activityMapper.toResponse(activity, activityMapper.preloadCategories(userId));
    }

    @Transactional
    public ActivityResponse updateActivity(Long userId, Long activityId, ActivityRequest request) {
        if (request.version() == null) {
            throw new BadRequestException("Version is required for optimistic locking");
        }
        Activity activity = requireOwnedActivity(userId, activityId);
        assertVersionMatch(userId, activity, request.version());

        activityValidator.validateTimeRange(request.startTime(), request.endTime());
        DailyPlan plan = planAnchorService.getOrCreateAndLockPlan(userId, request.activityDate());
        assertNoOverlap(userId, request.activityDate(), request.startTime(), request.endTime(), activity.getActivityId());

        Category category = categoryService.resolveAccessibleCategory(request.categoryId(), userId);
        ZoneId userZone = userService.getUserZoneId(userId);

        activity.setPlanId(plan.getPlanId());
        activity.setCategoryId(category != null ? category.getCategoryId() : null);
        activity.setTitle(request.title().trim());
        activity.setDescription(trimToNull(request.description()));
        activity.setActivityDate(request.activityDate());
        activity.setStartTime(request.startTime());
        activity.setEndTime(request.endTime());
        activity.setStartDatetime(calendarService.toUtcInstant(request.activityDate(), request.startTime(), userZone));
        activity.setEndDatetime(calendarService.toUtcInstant(request.activityDate(), request.endTime(), userZone));
        if (request.priority() != null) {
            activity.setPriority(request.priority());
        }
        activity.setRemarks(trimToNull(request.remarks()));
        activity.setUpdatedBy(userId);

        ActivityStatus nextStatus = request.status() != null ? request.status() : activity.getStatus();
        applyStatusAndActuals(
                activity,
                nextStatus,
                request.completionPercentage() != null
                        ? request.completionPercentage()
                        : activity.getCompletionPercentage(),
                request.actualStart() != null ? request.actualStart() : activity.getActualStart(),
                request.actualEnd() != null ? request.actualEnd() : activity.getActualEnd()
        );

        activity = activityRepository.saveAndFlush(activity);
        return activityMapper.toResponse(activity, activityMapper.preloadCategories(userId));
    }

    @Transactional
    public ActivityResponse updateStatus(Long userId, Long activityId, ActivityStatusUpdateRequest request) {
        Activity activity = requireOwnedActivity(userId, activityId);
        assertVersionMatch(userId, activity, request.version());

        Instant actualStart = request.actualStart() != null ? request.actualStart() : activity.getActualStart();
        Instant actualEnd = request.actualEnd() != null ? request.actualEnd() : activity.getActualEnd();
        if (request.remarks() != null) {
            activity.setRemarks(trimToNull(request.remarks()));
        }
        activity.setUpdatedBy(userId);

        applyStatusAndActuals(activity, request.status(), request.completionPercentage(), actualStart, actualEnd);
        activity = activityRepository.saveAndFlush(activity);
        return activityMapper.toResponse(activity, activityMapper.preloadCategories(userId));
    }

    @Transactional
    public void deleteActivity(Long userId, Long activityId) {
        Activity activity = requireOwnedActivity(userId, activityId);
        activity.setDeletedAt(Instant.now());
        activity.setUpdatedBy(userId);
        activityRepository.saveAndFlush(activity);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ActivityResponse> search(
            Long userId,
            String query,
            LocalDate from,
            LocalDate to,
            ActivityStatus status,
            int page,
            int size
    ) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRequestException("'to' date must be on or after 'from' date");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);
        String normalizedQuery = (query == null || query.isBlank()) ? null : query.trim();

        Page<Activity> results = activityRepository.searchUserActivities(
                userId, normalizedQuery, from, to, status, pageable);
        Map<Long, Category> categories = activityMapper.preloadCategories(userId);
        Page<ActivityResponse> mapped = results.map(a -> activityMapper.toResponse(a, categories));
        return PagedResponse.from(mapped);
    }

    public Activity requireOwnedActivity(Long userId, Long activityId) {
        Activity activity = activityRepository.findByActivityIdAndDeletedAtIsNull(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Activity not found"));
        if (!activity.getUserId().equals(userId)) {
            throw new ForbiddenException("You do not have permission to access this activity");
        }
        return activity;
    }

    public void assertNoOverlap(
            Long userId,
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime,
            Long excludeActivityId
    ) {
        List<Activity> overlaps = activityRepository.findOverlappingActivities(
                userId, date, startTime, endTime, excludeActivityId);
        if (!overlaps.isEmpty()) {
            Activity conflict = overlaps.get(0);
            throw new ConflictException(
                    String.format("Time slot %s-%s overlaps with existing activity '%s' (%s-%s)",
                            startTime, endTime, conflict.getTitle(), conflict.getStartTime(), conflict.getEndTime()),
                    Map.of(
                            "conflictType", "TIME_OVERLAP",
                            "conflictingActivityId", conflict.getActivityId(),
                            "conflictingTitle", conflict.getTitle(),
                            "conflictingStartTime", conflict.getStartTime().toString(),
                            "conflictingEndTime", conflict.getEndTime().toString()
                    )
            );
        }
    }

    public void assertVersionMatch(Long userId, Activity activity, Long expectedVersion) {
        if (!activity.getVersion().equals(expectedVersion)) {
            ActivityResponse serverState = activityMapper.toResponse(activity, activityMapper.preloadCategories(userId));
            throw new ConflictException(
                    "Version conflict: activity was updated elsewhere. Review server version and retry.",
                    Map.of(
                            "conflictType", "VERSION_MISMATCH",
                            "expectedVersion", expectedVersion,
                            "serverVersion", activity.getVersion(),
                            "serverRecord", serverState
                    )
            );
        }
    }

    public void applyStatusAndActuals(
            Activity activity,
            ActivityStatus status,
            BigDecimal requestedPercentage,
            Instant actualStart,
            Instant actualEnd
    ) {
        BigDecimal resolvedPct = activityValidator.resolveAndValidateCompletion(status, requestedPercentage);
        int actualMinutes = activityValidator.validateAndComputeActualMinutes(actualStart, actualEnd);

        activity.setStatus(status);
        activity.setCompletionPercentage(resolvedPct);
        activity.setActualStart(actualStart);
        activity.setActualEnd(actualEnd);
        activity.setActualDurationMinutes(actualMinutes);

        if (status == ActivityStatus.COMPLETED) {
            if (activity.getCompletedAt() == null) {
                activity.setCompletedAt(Instant.now());
            }
        } else {
            activity.setCompletedAt(null);
        }
    }

    private String resolveIdempotencyKey(String headerKey, String bodyKey) {
        if (headerKey != null && !headerKey.isBlank()) {
            return headerKey.trim();
        }
        if (bodyKey != null && !bodyKey.isBlank()) {
            return bodyKey.trim();
        }
        return null;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
