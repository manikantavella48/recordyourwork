package com.recordyourwork.planner.service;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.mapper.ActivityMapper;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.calendar.dto.HourlySlotDto;
import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.planner.dto.CopyPlanResponse;
import com.recordyourwork.planner.dto.DailyPlanResponse;
import com.recordyourwork.planner.dto.DailyPlanSummaryDto;
import com.recordyourwork.planner.dto.UpdateDailyPlanRequest;
import com.recordyourwork.planner.entity.DailyPlan;
import com.recordyourwork.planner.repository.DailyPlanRepository;
import com.recordyourwork.user.service.UserService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlannerService {

    private final DailyPlanRepository dailyPlanRepository;
    private final PlanAnchorService planAnchorService;
    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final CalendarService calendarService;
    private final UserService userService;

    public PlannerService(
            DailyPlanRepository dailyPlanRepository,
            PlanAnchorService planAnchorService,
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            CalendarService calendarService,
            UserService userService
    ) {
        this.dailyPlanRepository = dailyPlanRepository;
        this.planAnchorService = planAnchorService;
        this.activityRepository = activityRepository;
        this.activityMapper = activityMapper;
        this.calendarService = calendarService;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public DailyPlanResponse getTodayPlan(Long userId) {
        ZoneId userZone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(userZone);
        return getPlanForDate(userId, today);
    }

    @Transactional(readOnly = true)
    public DailyPlanResponse getPlanForDate(Long userId, LocalDate date) {
        ZoneId userZone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(userZone);
        DailyPlan plan = dailyPlanRepository.findByUserIdAndPlanDate(userId, date).orElse(null);

        List<HourlySlotDto> slots = calendarService.generateHourlySlots(date, userZone);
        Map<Long, Category> categories = activityMapper.preloadCategories(userId);
        List<ActivityResponse> activities = activityRepository.findActiveByUserAndDate(userId, date).stream()
                .map(a -> activityMapper.toResponse(a, categories))
                .toList();

        DailyPlanSummaryDto summary = computeSummary(activities);

        return new DailyPlanResponse(
                date,
                date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                userZone.getId(),
                date.equals(today),
                date.isBefore(today),
                date.isAfter(today),
                Instant.now(),
                plan != null ? plan.getDailyGoal() : null,
                plan != null ? plan.getDayNotes() : null,
                summary,
                slots,
                activities
        );
    }

    @Transactional
    public DailyPlanResponse updatePlanNotes(Long userId, LocalDate date, UpdateDailyPlanRequest request) {
        DailyPlan plan = planAnchorService.getOrCreateAndLockPlan(userId, date);
        plan.setDailyGoal(request.dailyGoal() != null ? request.dailyGoal().trim() : null);
        plan.setDayNotes(request.dayNotes() != null ? request.dayNotes().trim() : null);
        dailyPlanRepository.save(plan);
        return getPlanForDate(userId, date);
    }

    @Transactional
    public CopyPlanResponse copyPlan(Long userId, LocalDate sourceDate, LocalDate targetDate) {
        if (sourceDate.equals(targetDate)) {
            throw new BadRequestException("Target date must be different from source date");
        }

        List<Activity> sourceActivities = activityRepository.findActiveByUserAndDate(userId, sourceDate);
        if (sourceActivities.isEmpty()) {
            throw new BadRequestException("Source date has no activities to copy");
        }

        DailyPlan targetPlan = planAnchorService.getOrCreateAndLockPlan(userId, targetDate);
        List<Activity> existingTarget = activityRepository.findActiveByUserAndDate(userId, targetDate);

        List<Map<String, Object>> conflicts = new ArrayList<>();
        for (Activity src : sourceActivities) {
            for (Activity existing : existingTarget) {
                if (src.getStartTime().isBefore(existing.getEndTime())
                        && src.getEndTime().isAfter(existing.getStartTime())) {
                    conflicts.add(Map.of(
                            "sourceTitle", src.getTitle(),
                            "sourceTime", src.getStartTime() + "-" + src.getEndTime(),
                            "existingActivityId", existing.getActivityId(),
                            "existingTitle", existing.getTitle(),
                            "existingTime", existing.getStartTime() + "-" + existing.getEndTime()
                    ));
                }
            }
        }

        if (!conflicts.isEmpty()) {
            throw new ConflictException(
                    "Cannot copy plan because " + conflicts.size()
                            + " activity interval(s) conflict with existing activities on " + targetDate,
                    Map.of("conflictType", "COPY_OVERLAP", "conflicts", conflicts)
            );
        }

        ZoneId userZone = userService.getUserZoneId(userId);
        Map<Long, Category> categories = activityMapper.preloadCategories(userId);
        List<ActivityResponse> copiedResponses = new ArrayList<>(sourceActivities.size());

        for (Activity src : sourceActivities) {
            Activity copy = new Activity();
            copy.setActivityUuid(UUID.randomUUID().toString());
            copy.setUserId(userId);
            copy.setPlanId(targetPlan.getPlanId());
            copy.setCategoryId(src.getCategoryId());
            copy.setTitle(src.getTitle());
            copy.setDescription(src.getDescription());
            copy.setActivityDate(targetDate);
            copy.setStartTime(src.getStartTime());
            copy.setEndTime(src.getEndTime());
            copy.setStartDatetime(calendarService.toUtcInstant(targetDate, src.getStartTime(), userZone));
            copy.setEndDatetime(calendarService.toUtcInstant(targetDate, src.getEndTime(), userZone));
            copy.setPriority(src.getPriority());
            copy.setStatus(ActivityStatus.NOT_STARTED);
            copy.setCompletionPercentage(BigDecimal.ZERO);
            copy.setActualDurationMinutes(0);
            copy.setRemarks(null);
            copy.setUpdatedBy(userId);

            Activity saved = activityRepository.save(copy);
            copiedResponses.add(activityMapper.toResponse(saved, categories));
        }

        return new CopyPlanResponse(sourceDate, targetDate, copiedResponses.size(), copiedResponses);
    }

    private DailyPlanSummaryDto computeSummary(List<ActivityResponse> activities) {
        int completed = 0;
        int inProgress = 0;
        int partial = 0;
        int notStarted = 0;
        int skipped = 0;
        int plannedMinutes = 0;
        int actualMinutes = 0;
        double sumPct = 0.0;

        for (ActivityResponse a : activities) {
            plannedMinutes += a.plannedDurationMinutes();
            actualMinutes += a.actualDurationMinutes();
            sumPct += a.completionPercentage() != null ? a.completionPercentage().doubleValue() : 0.0;
            switch (a.status()) {
                case COMPLETED -> completed++;
                case IN_PROGRESS -> inProgress++;
                case PARTIALLY_COMPLETED -> partial++;
                case NOT_STARTED -> notStarted++;
                case SKIPPED -> skipped++;
            }
        }

        double avgPct = activities.isEmpty() ? 0.0 : Math.round((sumPct / activities.size()) * 100.0) / 100.0;
        return new DailyPlanSummaryDto(
                activities.size(),
                completed,
                inProgress,
                partial,
                notStarted,
                skipped,
                plannedMinutes,
                actualMinutes,
                avgPct
        );
    }
}
